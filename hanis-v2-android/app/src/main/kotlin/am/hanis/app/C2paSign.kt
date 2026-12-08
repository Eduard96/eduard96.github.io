package am.hanis.app

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.bouncycastle.asn1.ASN1ObjectIdentifier
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.AlgorithmIdentifier
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.ExtendedKeyUsage
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.KeyPurposeId
import org.bouncycastle.asn1.x509.KeyUsage
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.ContentSigner
import org.bouncycastle.operator.DefaultSignatureAlgorithmIdentifierFinder
import org.contentauth.c2pa.Builder
import org.contentauth.c2pa.FileStream
import org.contentauth.c2pa.Signer
import org.contentauth.c2pa.SigningAlgorithm
import org.contentauth.c2pa.derToRawSignature
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date

/**
 * Встраивает в видео манифест C2PA (Content Credentials).
 * Цепочка аттестации Android не подходит C2PA как сертификат подписи (нет нужного назначения ключа),
 * поэтому приложение держит свой «удостоверяющий центр устройства» (ключ тоже в защищённом чипе)
 * и выпускает им сертификат для ключа съёмки с назначением «подпись документов».
 * Аттестация от производителя остаётся рядом, в attestation.pem — она доказывает, что оба ключа в чипе.
 */
object C2paSign {
    private const val CA_ALIAS = "hanis-device-ca"

    private fun ks(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun signerFor(key: PrivateKey): ContentSigner = object : ContentSigner {
        private val buf = ByteArrayOutputStream()
        override fun getAlgorithmIdentifier(): AlgorithmIdentifier = DefaultSignatureAlgorithmIdentifierFinder().find("SHA256withECDSA")
        override fun getOutputStream(): OutputStream = buf
        override fun getSignature(): ByteArray {
            val s = Signature.getInstance("SHA256withECDSA"); s.initSign(key); s.update(buf.toByteArray()); return s.sign()
        }
    }

    private fun pem(c: X509Certificate) =
        "-----BEGIN CERTIFICATE-----\n" + Base64.encodeToString(c.encoded, Base64.DEFAULT) + "-----END CERTIFICATE-----\n"

    /** Сертификат «центра устройства»: создаётся один раз, ключ в чипе. */
    private fun deviceCa(caFile: File): Pair<PrivateKey, X509Certificate> {
        val ks = ks()
        if (!ks.containsAlias(CA_ALIAS)) {
            val spec = KeyGenParameterSpec.Builder(CA_ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256).build()
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply { initialize(spec) }.generateKeyPair()
            caFile.delete()
        }
        val key = ks.getKey(CA_ALIAS, null) as PrivateKey
        if (caFile.exists()) {
            val c = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(caFile.readBytes())) as X509Certificate
            return key to c
        }
        val pub = ks.getCertificate(CA_ALIAS).publicKey
        val name = X500Name("CN=HANIS Device CA, O=HANIS, OU=" + android.os.Build.MODEL)
        val now = System.currentTimeMillis()
        val util = JcaX509ExtensionUtils()
        val b = JcaX509v3CertificateBuilder(name, BigInteger.valueOf(now), Date(now - 86_400_000L), Date(now + 20L * 365 * 86_400_000L), name, pub)
            .addExtension(Extension.basicConstraints, true, BasicConstraints(0))
            .addExtension(Extension.keyUsage, true, KeyUsage(KeyUsage.keyCertSign or KeyUsage.cRLSign))
            .addExtension(Extension.subjectKeyIdentifier, false, util.createSubjectKeyIdentifier(pub))
        val cert = JcaX509CertificateConverter().getCertificate(b.build(signerFor(key)))
        caFile.writeBytes(cert.encoded)
        return key to cert
    }

    private fun leaf(alias: String, pub: PublicKey, caKey: PrivateKey, ca: X509Certificate): X509Certificate {
        val now = System.currentTimeMillis()
        val util = JcaX509ExtensionUtils()
        val eku = ExtendedKeyUsage(arrayOf(KeyPurposeId.id_kp_emailProtection, KeyPurposeId.getInstance(ASN1ObjectIdentifier("1.3.6.1.5.5.7.3.36"))))
        val b = JcaX509v3CertificateBuilder(X500Name(ca.subjectX500Principal.name), BigInteger.valueOf(now), Date(now - 86_400_000L),
            Date(now + 5L * 365 * 86_400_000L), X500Name("CN=HANIS capture $alias, O=HANIS"), pub)
            .addExtension(Extension.basicConstraints, true, BasicConstraints(false))
            .addExtension(Extension.keyUsage, true, KeyUsage(KeyUsage.digitalSignature))
            .addExtension(Extension.extendedKeyUsage, false, eku)
            .addExtension(Extension.subjectKeyIdentifier, false, util.createSubjectKeyIdentifier(pub))
            .addExtension(Extension.authorityKeyIdentifier, false, util.createAuthorityKeyIdentifier(ca))
        return JcaX509CertificateConverter().getCertificate(b.build(signerFor(caKey)))
    }

    @JvmStatic
    fun sign(src: File, dst: File, alias: String, caFile: File, title: String): String {
        val ks = ks()
        val key = ks.getKey(alias, null) as PrivateKey
        val (caKey, ca) = deviceCa(caFile)
        val leafCert = leaf(alias, ks.getCertificate(alias).publicKey, caKey, ca)
        val chain = pem(leafCert) + pem(ca)
        File(dst.parentFile, "c2pa_chain.pem").writeText(chain)
        val manifest = """
            {"claim_generator":"HANIS/2.0","title":"$title",
             "assertions":[{"label":"c2pa.actions","data":{"actions":[{"action":"c2pa.created",
               "digitalSourceType":"http://cv.iptc.org/newscodes/digitalsourcetype/digitalCapture"}]}}]}
        """.trimIndent()
        val signer = Signer.withCallback(SigningAlgorithm.ES256, chain, null) { data ->
            val s = Signature.getInstance("SHA256withECDSA")
            s.initSign(key)
            s.update(data)
            derToRawSignature(s.sign(), 32)
        }
        val builder = Builder.fromJson(manifest)
        val input = FileStream(src, FileStream.Mode.READ)
        val output = FileStream(dst, FileStream.Mode.WRITE)
        var ok = false
        try {
            builder.sign("video/mp4", input, output, signer)
            ok = true
        } finally {
            builder.close(); input.close(); output.close(); signer.close()
            if (!ok) dst.delete()
        }
        return "C2PA встроен: ${dst.name}, ${dst.length() / 1024} КБ (сертификат от «центра устройства» HANIS, ключ в чипе)"
    }
}
