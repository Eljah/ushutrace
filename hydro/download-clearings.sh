#!/usr/bin/env bash
# Download and align the satellite sources for the Yushut. Usage from repository root:
# bash hydro/download-clearings.sh hydro/target/clearings
# Requires curl, GDAL (tested with 3.10.3), sha256sum and ~1.6 GiB of space.
# Original GeoTIFFs are retained locally and rechecked on every run.
set -euo pipefail
export LC_ALL=C
out=${1:-hydro/target/clearings}
mkdir -p "$out"
cd "$out"
tmp=$(mktemp -d .align.XXXXXXXX)
trap 'rm -rf -- "$tmp"' EXIT

wc_url=https://esa-worldcover.s3.eu-central-1.amazonaws.com/v200/2021/map/ESA_WorldCover_10m_2021_v200_N54E048_Map.tif
root=https://sentinel-cogs.s3.us-west-2.amazonaws.com/sentinel-s2-l2a-cogs/39/V/UC/2026
may=$root/5/S2C_39VUC_20260518_0_L2A
aug=$root/8/S2C_39VUC_20260829_0_L2A

check_hash() {
    printf '%s  %s\n' "$1" "$2" | sha256sum --check -
}

# All outputs have 3600 columns and 7500 rows. Upper-left corner E 332000 N 6295000.
# 10 m east per column and 10 m south per row. The 20 m SCL mask is sampled nearest.
# ENVI files have zero header bytes. TCI is RGB, bytes interleaved per pixel.
# wc and SCL are unsigned bytes. B04 and B08 are little-endian unsigned 16-bit samples.
align_source() {
    local url=$1 input=$2 key=$3 checksum=$4 pixels=$5
    if [[ ! -f $input ]]; then
        curl -fLsS --retry 3 --connect-timeout 30 --max-time 600 -o "$tmp/$input" "$url"
        check_hash "$checksum" "$tmp/$input"
        mv "$tmp/$input" "$input"
    else
        check_hash "$checksum" "$input"
    fi
    gdalwarp -q -te 332000 6220000 368000 6295000 -t_srs EPSG:32639 \
        -tr 10 10 -r near -ovr NONE -co COMPRESS=DEFLATE -co TILED=YES \
        "$input" "$tmp/$key.tif"
    gdal_translate -q -of ENVI -co INTERLEAVE=BIP "$tmp/$key.tif" "$tmp/$key.raw"
    check_hash "$pixels" "$tmp/$key.raw"
    mv "$tmp/$key.tif" "$tmp/$key.raw" "$tmp/$key.hdr" .
}

cat > SATELLITE-SOURCES.txt <<'NOTICE'
© ESA WorldCover project 2021 / Contains modified Copernicus Sentinel data (2021) processed by ESA WorldCover consortium
Zanaga, D. et al. (2022). ESA WorldCover 10 m 2021 v200. https://doi.org/10.5281/zenodo.7254221
WorldCover is licensed under CC BY 4.0. https://creativecommons.org/licenses/by/4.0/
Contains modified Copernicus Sentinel data 2026
https://ewds.climate.copernicus.eu/licences/ec-sentinel
Sentinel-2 Cloud-Optimized GeoTIFFs accessed 2026-12-28 via https://registry.opendata.aws/sentinel-2-l2a-cogs/
S2C_39VUC_20260518_0_L2A (TCI, SCL), S2C_39VUC_20260829_0_L2A (TCI, SCL, B04, B08).
Changes include cropping and resampling on a shared UTM 39N 10 m grid for analysis.
NOTICE

align_source "$wc_url" worldcover.tif wc \
    a0b002aff9df48879180c44563447debaa9a80db35818430bd0827fcc8cdffca \
    1cbf11394849332c8570dffdae557663cd1dedfbc9d941f400cafc3042ade4e7
align_source "$aug/SCL.tif" aug-SCL.tif SCL \
    32f3bf4d65f811b53f448e756eca7df41818acb3abed4f589c856331298b990d \
    15046e9a186070ec4956e01fdc1b6d658df92756a2641fd0382efffece935645
align_source "$aug/B04.tif" aug-B04.tif B04 \
    10199a6cc0976b0a4dcfaebd4ea3e8850162b9997ed9888474690244313d3c07 \
    9486bde2e7aebc062a58950eb838345d4c8f5d3bdfa3a7268982e27ab77d7c2d
align_source "$aug/B08.tif" aug-B08.tif B08 \
    aac1006a4074b747db52cc061c4831a32b56529a131f0bbd29726ffa9bffd3ad \
    b1ad50e5a7497d78c8d3316be3ba2b90a691de128465981e4024c6cefeac712b
align_source "$aug/TCI.tif" aug-TCI.tif TCI \
    f8f148e39662c68801d9980b422ed0c1264d53f1ca05a1181eb2d4d002c57d63 \
    538cf5b95c18857a20e6b1e70d75c2d1729623eed0b4337f05d08dd2addd9aab
align_source "$may/SCL.tif" may-SCL.tif MSCL \
    e1066b70783bf5f39d0eb870ba698d7beb378916fbe84f183a78fd94282c7c5f \
    c8b61e1f2f92f7dfda53d5a3d94c96437eed25e017a9327bd2cffaa764c2d9d2
align_source "$may/TCI.tif" may-TCI.tif MTCI \
    b43e28dee90aab522e2f43352d7a7b8bc6fb0952b6ca99c26010c21ec3f7b9c6 \
    4fe80e9d11f8b0207a85fa52b2ef9cf5fb5dc512ef9340f960ab27759bd7920b
