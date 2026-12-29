package ru.eljah.ushu.server;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseToken;

import java.util.Map;

final class FirebaseIdentity implements ProgressHttp.Identity {
    private final FirebaseAuth auth;

    FirebaseIdentity(FirebaseAuth auth) { this.auth = auth; }

    @Override public String uid(String token) throws FirebaseAuthException {
        try {
            FirebaseToken verified = auth.verifyIdToken(token, true);
            Object info = verified.getClaims().get("firebase");
            return verified.getTenantId() == null && accepts(info) ? verified.getUid() : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        } catch (FirebaseAuthException invalid) {
            if (invalid.getAuthErrorCode() == null) throw invalid;
            return switch (invalid.getAuthErrorCode()) {
                case EXPIRED_ID_TOKEN, INVALID_ID_TOKEN, REVOKED_ID_TOKEN, USER_DISABLED,
                     USER_NOT_FOUND, TENANT_ID_MISMATCH -> null;
                default -> throw invalid;
            };
        }
    }

    static boolean accepts(Object info) {
        if (!(info instanceof Map<?,?> firebase)) return false;
        Object provider = firebase.get("sign_in_provider");
        return "google.com".equals(provider) || "password".equals(provider);
    }
}
