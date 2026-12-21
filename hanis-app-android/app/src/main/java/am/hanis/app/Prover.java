package am.hanis.app;

import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyInfo;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Подпись съёмки. Для каждой съёмки в защищённом чипе создаётся новый ключ.
 * В его аттестацию (сертификат от производителя) записывается хеш манифеста — так чип подтверждает:
 * «этот ключ живёт во мне и создан для вот этих файлов». Затем ключ подписывает манифест.
 */
final class Prover {
    private Prover() {}

    static final String[] SKIP = {"manifest.json", "manifest.sig", "attestation.pem", "proof.txt", "video.c2pa.mp4", "c2pa_chain.pem"};

    /** Собирает манифест по всем файлам папки, подписывает. Возвращает строку-итог для показа. */
    static String sign(File dir, String extraJson) {
        try {
            List<File> files = new ArrayList<>();
            collect(dir, files);
            StringBuilder m = new StringBuilder("{\n\"format\":\"hanis-manifest-1\",\n\"app\":\"am.hanis.social 3.0\",\n\"device\":")
                    .append(Util.deviceJson()).append(",\n\"signed_at_ms\":").append(System.currentTimeMillis())
                    .append(",\n\"capture\":").append(extraJson == null ? "{}" : extraJson).append(",\n\"files\":[\n");
            String base = dir.getAbsolutePath() + "/";
            for (int i = 0; i < files.size(); i++) {
                File f = files.get(i);
                m.append(String.format(Locale.US, "{\"path\":\"%s\",\"bytes\":%d,\"sha256\":\"%s\"}%s\n",
                        Util.esc(f.getAbsolutePath().replace(base, "")), f.length(), Util.sha256(f), i < files.size() - 1 ? "," : ""));
            }
            m.append("]\n}\n");
            byte[] manifest = m.toString().getBytes(StandardCharsets.UTF_8);
            byte[] challenge = Util.sha256(manifest);

            String alias = "hanis-" + dir.getName();
            String level = generate(alias, challenge);
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            PrivateKey pk = (PrivateKey) ks.getKey(alias, null);
            Signature s = Signature.getInstance("SHA256withECDSA");
            s.initSign(pk);
            s.update(manifest);
            byte[] sig = s.sign();
            Certificate[] chain = ks.getCertificateChain(alias);

            Util.writeBytes(new File(dir, "manifest.json"), manifest);
            Util.writeText(new File(dir, "manifest.sig"), Base64.encodeToString(sig, Base64.NO_WRAP));
            StringBuilder pem = new StringBuilder();
            for (Certificate c : chain)
                pem.append("-----BEGIN CERTIFICATE-----\n").append(Base64.encodeToString(c.getEncoded(), Base64.DEFAULT)).append("-----END CERTIFICATE-----\n");
            Util.writeText(new File(dir, "attestation.pem"), pem.toString());
            String summary = "Подписано ключом из " + level + ". Аттестация: " + chain.length + " сертификатов, в неё записан хеш манифеста "
                    + Util.hex(challenge).substring(0, 16) + "…";
            File video = new File(dir, "video.mp4");
            if (video.exists()) {
                try {
                    summary += "\n" + C2paSign.sign(video, new File(dir, "video.c2pa.mp4"), alias, new File(dir.getParentFile().getParentFile(), "hanis_device_ca.der"), "HANIS " + dir.getName());
                } catch (Throwable t) {
                    //noinspection ResultOfMethodCallIgnored
                    new File(dir, "video.c2pa.mp4").delete();
                    summary += "\nC2PA не встроен: " + t.getClass().getSimpleName() + " " + t.getMessage();
                }
            }
            Util.writeText(new File(dir, "proof.txt"), summary);
            return summary;
        } catch (Exception e) {
            String s = "Подпись не удалась: " + e.getClass().getSimpleName() + " " + e.getMessage();
            Util.writeText(new File(dir, "proof.txt"), s);
            return s;
        }
    }

    private static String generate(String alias, byte[] challenge) throws Exception {
        Exception last = null;
        for (boolean strong : new boolean[]{true, false}) {
            try {
                KeyGenParameterSpec.Builder b = new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .setAttestationChallenge(challenge);
                if (strong) b.setIsStrongBoxBacked(true);
                KeyPairGenerator kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore");
                kpg.initialize(b.build());
                kpg.generateKeyPair();
                return securityLevel(alias, strong);
            } catch (Exception e) {
                last = e;
            }
        }
        throw last;
    }

    private static String securityLevel(String alias, boolean strong) {
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            PrivateKey pk = (PrivateKey) ks.getKey(alias, null);
            KeyInfo info = KeyFactory.getInstance(pk.getAlgorithm(), "AndroidKeyStore").getKeySpec(pk, KeyInfo.class);
            if (Build.VERSION.SDK_INT >= 31) {
                int lvl = info.getSecurityLevel();
                if (lvl == KeyProperties.SECURITY_LEVEL_STRONGBOX) return "отдельного защищённого чипа (StrongBox)";
                if (lvl == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT) return "защищённой зоны процессора (TEE)";
                return "программного хранилища (без чипа)";
            }
            return strong ? "отдельного защищённого чипа (StrongBox)" : "защищённого хранилища";
        } catch (Exception e) {
            return strong ? "StrongBox" : "хранилища Android";
        }
    }

    private static void collect(File f, List<File> out) {
        if (f.isDirectory()) {
            File[] l = f.listFiles();
            if (l == null) return;
            Arrays.sort(l);
            for (File c : l) collect(c, out);
            return;
        }
        String n = f.getName();
        for (String s : SKIP) if (n.equals(s)) return;
        if (n.startsWith("hanis-proof-") || n.equals("gallery_uri.txt")) return;
        out.add(f);
    }

    /** Проверка: хеши всех файлов совпадают с манифестом и подпись манифеста верна. */
    static String verify(File dir) {
        try {
            File mf = new File(dir, "manifest.json");
            if (!mf.exists()) return "✗ Манифеста нет — съёмка не подписана";
            byte[] manifest = Util.readText(mf).getBytes(StandardCharsets.UTF_8);
            byte[] sig = Base64.decode(Util.readText(new File(dir, "manifest.sig")), Base64.DEFAULT);
            String pem = Util.readText(new File(dir, "attestation.pem"));
            int a = pem.indexOf("-----BEGIN CERTIFICATE-----"), z = pem.indexOf("-----END CERTIFICATE-----");
            String b64 = pem.substring(a + 27, z).replaceAll("\\s", "");
            X509Certificate cert = (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(new ByteArrayInputStream(Base64.decode(b64, Base64.DEFAULT)));
            Signature s = Signature.getInstance("SHA256withECDSA");
            s.initVerify(cert.getPublicKey());
            s.update(manifest);
            boolean sigOk = s.verify(sig);
            String text = new String(manifest, StandardCharsets.UTF_8);
            int bad = 0, total = 0, from = 0;
            while (true) {
                int p = text.indexOf("\"path\":\"", from);
                if (p < 0) break;
                int pe = text.indexOf('"', p + 8);
                String path = text.substring(p + 8, pe);
                int h = text.indexOf("\"sha256\":\"", pe);
                String hash = text.substring(h + 10, h + 74);
                total++;
                if (!Util.sha256(new File(dir, path)).equals(hash)) bad++;
                from = h + 74;
            }
            if (!sigOk) return "✗ Подпись манифеста НЕ сходится";
            if (bad > 0) return "✗ Изменено файлов после подписи: " + bad + " из " + total;
            return "✓ Подпись верна, все " + total + " файлов не изменялись";
        } catch (Exception e) {
            return "✗ Проверка не удалась: " + e.getMessage();
        }
    }
}
