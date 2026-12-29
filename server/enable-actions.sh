#!/usr/bin/env bash
# Optional one-time setup in Cloud Shell, after deploy.sh. No service account keys.
set -euo pipefail
project=ushutrace
number=349405259296
region=europe-west1
service=ushutrace
runtime="ushu-progress@$project.iam.gserviceaccount.com"
release_id=ushu-releaser
releaser="$release_id@$project.iam.gserviceaccount.com"
repository=ushu-releases
pool=ushu-github
pool_name="projects/$number/locations/global/workloadIdentityPools/$pool"
provider="$pool_name/providers/main"
issuer=https://token.actions.githubusercontent.com
repo_id=1512174350
principal="principalSet://iam.googleapis.com/$pool_name/attribute.repository_id/$repo_id"
workflow=Eljah/ushutrace/.github/workflows/cloud-run.yml@refs/heads/main
scope="assertion.repository_id=='$repo_id' && assertion.repository_owner_id=='2749858' && assertion.ref=='refs/heads/main' && assertion.workflow_ref=='$workflow'"
manual="$scope && assertion.event_name=='workflow_dispatch'"
condition="$scope && (assertion.event_name=='push' || assertion.event_name=='workflow_dispatch')"
mapping='google.subject=assertion.sub,attribute.repository_id=assertion.repository_id,attribute.repository_owner_id=assertion.repository_owner_id,attribute.ref=assertion.ref,attribute.workflow_ref=assertion.workflow_ref,attribute.event_name=assertion.event_name'

die() { echo "$*" >&2; exit 1; }
gc() { gcloud --project="$project" --quiet "$@"; }
# Only retry idempotent bindings during IAM propagation.
grant() {
  local delay message
  for delay in 0 5 10 20 30 60; do
    sleep "$delay"
    if message=$(gc "$@" --condition=None --format=none 2>&1); then return 0; fi
    echo "$message" >&2
    grep -Eiq 'service account .*does not exist|not found|NOT_FOUND|please wait a few minutes|SERVICE_DISABLED' <<<"$message" || return 1
  done
  return 1
}

gc projects describe "$project" --format=json |
  jq -e --arg id "$project" --arg num "$number" '.projectId == $id and (.projectNumber|tostring) == $num' >/dev/null ||
  die "Expected project $project ($number). Check gcloud auth list."
gc run services describe "$service" --region="$region" --format=json |
  jq -e --arg sa "$runtime" '.metadata.labels["ushu-module"] == "progress" and .spec.template.spec.serviceAccountName == $sa' >/dev/null ||
  die "Expected the managed Cloud Run service. Run deploy.sh first."

# Validate resources before creating anything or granting access.
accounts=$(gc iam service-accounts list --format=json)
jq -e --arg sa "$runtime" 'any(.[]; .email == $sa and .disabled != true and .displayName == "UshuTrace ushu-progress")' \
  <<<"$accounts" >/dev/null || die "Unexpected or inactive runtime account."
account=$(jq -c --arg sa "$releaser" '.[] | select(.email == $sa)' <<<"$accounts")
if [[ -n "$account" ]]; then
  jq -e --arg name "UshuTrace $release_id" '.disabled != true and .displayName == $name' <<<"$account" >/dev/null ||
    die "Unexpected or inactive release account."
  gc iam service-accounts keys list --iam-account="$releaser" --managed-by=user --format=json |
    jq -e 'length == 0' >/dev/null || die "Release account must have no user-managed keys."
  gc iam service-accounts get-iam-policy "$releaser" --format=json |
    jq -e --arg p "$principal" 'all(.bindings[]?; .role == "roles/iam.workloadIdentityUser" and .members == [$p] and .condition == null)' >/dev/null ||
    die "Unexpected permissions on the release account."
fi
gc projects get-iam-policy "$project" --format=json |
  jq -e --arg sa "serviceAccount:$releaser" 'all(.bindings[]?.members[]?; . != $sa)' >/dev/null ||
  die "The release account must not have project-wide roles."
repo=$(gc artifacts repositories list --location="$region" --format=json |
  jq -c --arg id "$repository" '.[] | select((.name | split("/") | last) == $id)')
if [[ -n "$repo" ]]; then
  jq -e '.format == "DOCKER" and (.mode // "STANDARD_REPOSITORY") == "STANDARD_REPOSITORY" and .labels["ushu-module"] == "progress"' \
    <<<"$repo" >/dev/null || die "Unexpected Artifact Registry repository $repository."
fi

# principalSet is scoped to the entire pool. Never share it with another provider.
existing_pool=$(gc iam workload-identity-pools list --location=global --show-deleted --format=json |
  jq -c --arg id "$pool_name" '.[] | select(.name == $id)')
providers='[]'
if [[ -n "$existing_pool" ]]; then
  jq -e '.displayName == "UshuTrace GitHub" and .state == "ACTIVE" and .disabled != true and
    (.mode == null or .mode == "MODE_UNSPECIFIED" or .mode == "FEDERATION_ONLY")' <<<"$existing_pool" >/dev/null ||
    die "Unexpected, disabled or deleted workload identity pool."
  providers=$(gc iam workload-identity-pools providers list --location=global --workload-identity-pool="$pool" --show-deleted --format=json)
  jq -e --arg id "$provider" --arg issuer "$issuer" --arg cond "$condition" --arg manual "$manual" --arg map "$mapping" '
    type == "array" and (length == 0 or (length == 1 and (.[0] |
      .name == $id and .state == "ACTIVE" and .disabled != true and .oidc.issuerUri == $issuer and
      (.oidc.allowedAudiences | length) == 0 and (.oidc.jwksJson | length) == 0 and (.actorProviders | length) == 0 and
      ((.oidc.discoveryUri // "") == "" or .oidc.discoveryUri == ($issuer + "/.well-known/openid-configuration")) and
      (.attributeCondition == $cond or .attributeCondition == $manual) and .attributeMapping == ($map | split(",") | map(split("=") | {(.[0]): .[1]}) | add)
    )))' <<<"$providers" >/dev/null || die "Unexpected provider or trust settings in $pool. No changes made."
fi

gc services enable iamcredentials.googleapis.com sts.googleapis.com
if [[ -z "$account" ]]; then
  gc iam service-accounts create "$release_id" --display-name="UshuTrace $release_id"
fi
if [[ -z "$repo" ]]; then
  gc artifacts repositories create "$repository" --location="$region" --repository-format=docker --labels=ushu-module=progress
fi
if [[ -z "$existing_pool" ]]; then
  gc iam workload-identity-pools create "$pool" --location=global --display-name="UshuTrace GitHub"
fi
if jq -e 'length == 0' <<<"$providers" >/dev/null; then
  gc iam workload-identity-pools providers create-oidc main --location=global --workload-identity-pool="$pool" \
    --issuer-uri="$issuer" --attribute-mapping="$mapping" --attribute-condition="$condition"
elif jq -e --arg old "$manual" '.[0].attributeCondition == $old' <<<"$providers" >/dev/null; then
  # Only migrate our exact former policy. All issuer, mapping and pool checks above still apply.
  gc iam workload-identity-pools providers update-oidc main --location=global --workload-identity-pool="$pool" \
    --attribute-condition="$condition"
fi

grant artifacts repositories add-iam-policy-binding "$repository" --location="$region" \
  --member="serviceAccount:$releaser" --role=roles/artifactregistry.writer
grant iam service-accounts add-iam-policy-binding "$runtime" \
  --member="serviceAccount:$releaser" --role=roles/iam.serviceAccountUser
grant run services add-iam-policy-binding "$service" --region="$region" \
  --member="serviceAccount:$releaser" --role=roles/run.developer
grant iam service-accounts add-iam-policy-binding "$releaser" \
  --member="$principal" --role=roles/iam.workloadIdentityUser
echo "Enabled automatic and manual releases from $workflow via $provider and $releaser."
echo "Allow several minutes for IAM propagation before starting the workflow."
