package com.mustafa.likho;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** API key encrypted with Android Keystore (AES-GCM), stored only on device. */
public class Prefs {
    private static final String FILE = "likho";
    private static final String ALIAS = "likho-key";

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static String model(Context c) {
        String m = sp(c).getString("model", "").trim();
        return m.isEmpty() ? Gemini.DEFAULT_MODEL : m;
    }

    public static void setModel(Context c, String m) {
        sp(c).edit().putString("model", m.trim()).apply();
    }

    public static Gemini.Tone tone(Context c) {
        return Gemini.Tone.from(sp(c).getString("tone", "PROFESSIONAL"));
    }

    public static void setTone(Context c, Gemini.Tone t) {
        sp(c).edit().putString("tone", t.name()).apply();
    }

    public static boolean hasKey(Context c) {
        return sp(c).contains("key_enc");
    }

    public static void setKey(Context c, String key) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, secretKey());
            byte[] iv = cipher.getIV();
            byte[] enc = cipher.doFinal(key.trim().getBytes(StandardCharsets.UTF_8));
            String stored = Base64.encodeToString(iv, Base64.NO_WRAP) + ":"
                    + Base64.encodeToString(enc, Base64.NO_WRAP);
            sp(c).edit().putString("key_enc", stored).apply();
        } catch (Exception e) {
            // Keystore unavailable (rare): fall back to private prefs so app still works.
            sp(c).edit().putString("key_enc", "plain:" + key.trim()).apply();
        }
    }

    public static String key(Context c) {
        String stored = sp(c).getString("key_enc", null);
        if (stored == null) return null;
        if (stored.startsWith("plain:")) return stored.substring(6);
        try {
            String[] parts = stored.split(":", 2);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, secretKey(),
                    new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
            byte[] dec = cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP));
            return new String(dec, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    private static SecretKey secretKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) {
            return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
        }
        KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return gen.generateKey();
    }
}
