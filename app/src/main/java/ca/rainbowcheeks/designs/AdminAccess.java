package ca.rainbowcheeks.designs;

import android.content.SharedPreferences;
import android.os.SystemClock;
import android.util.Base64;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class AdminAccess {
    private final SharedPreferences preferences;
    private boolean unlocked;

    AdminAccess(SharedPreferences preferences) {
        this.preferences = preferences;
    }

    boolean hasPin() {
        return preferences.contains("pin_hash");
    }

    String unlock(String pin) {
        if (!pin.matches("[0-9]{4,8}")) return "Enter a PIN with 4 to 8 digits.";

        long now = SystemClock.elapsedRealtime();
        long blockedUntil = preferences.getLong("blocked_until", 0);
        if (blockedUntil > now && blockedUntil - now <= 30000) {
            return "Too many attempts. Wait 30 seconds and try again.";
        }

        try {
            byte[] salt;
            if (!hasPin()) {
                salt = new byte[16];
                new SecureRandom().nextBytes(salt);
                boolean saved = preferences.edit()
                        .putString("pin_salt", encode(salt))
                        .putString("pin_hash", encode(hash(pin, salt)))
                        .commit();
                if (!saved) return "Could not save the PIN. Try again.";
            } else {
                salt = Base64.decode(preferences.getString("pin_salt", ""), Base64.NO_WRAP);
                byte[] expected = Base64.decode(preferences.getString("pin_hash", ""), Base64.NO_WRAP);
                if (!MessageDigest.isEqual(expected, hash(pin, salt))) {
                    int attempts = preferences.getInt("failed_attempts", 0) + 1;
                    if (attempts >= 5) {
                        preferences.edit().remove("failed_attempts")
                                .putLong("blocked_until", now + 30000).commit();
                        return "Too many attempts. Wait 30 seconds and try again.";
                    }
                    preferences.edit().putInt("failed_attempts", attempts).commit();
                    return "That PIN does not match.";
                }
            }
            preferences.edit().remove("failed_attempts").remove("blocked_until").apply();
            unlocked = true;
            return "";
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            return "Could not verify the PIN.";
        }
    }

    boolean isUnlocked() {
        return unlocked;
    }

    void lock() {
        unlocked = false;
    }

    private static String encode(byte[] bytes) {
        return Base64.encodeToString(bytes, Base64.NO_WRAP);
    }

    private static byte[] hash(String pin, byte[] salt) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, 120000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }
}
