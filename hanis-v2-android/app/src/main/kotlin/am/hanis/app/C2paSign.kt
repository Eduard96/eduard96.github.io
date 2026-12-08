package am.hanis.app

import org.contentauth.c2pa.Builder
import org.contentauth.c2pa.FileStream
import org.contentauth.c2pa.Signer
import org.contentauth.c2pa.SigningAlgorithm
import org.contentauth.c2pa.derToRawSignature
import java.io.File
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature

/**
 * Встраивает в видео манифест C2PA (Content Credentials).
 * Подпись делает тот же ключ из защищённого чипа, что и манифест HANIS; сертификат — цепочка аттестации.
 */
object C2paSign {
    @JvmStatic
    fun sign(src: File, dst: File, alias: String, chainPem: String, title: String): String {
        val manifest = """
            {"claim_generator":"HANIS/2.0","title":"$title",
             "assertions":[{"label":"c2pa.actions","data":{"actions":[{"action":"c2pa.created",
               "digitalSourceType":"http://cv.iptc.org/newscodes/digitalsourcetype/digitalCapture"}]}}]}
        """.trimIndent()
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = ks.getKey(alias, null) as PrivateKey
        val signer = Signer.withCallback(SigningAlgorithm.ES256, chainPem, null) { data ->
            val s = Signature.getInstance("SHA256withECDSA")
            s.initSign(key)
            s.update(data)
            derToRawSignature(s.sign(), 32)
        }
        val builder = Builder.fromJson(manifest)
        val input = FileStream(src, FileStream.Mode.READ)
        val output = FileStream(dst, FileStream.Mode.WRITE)
        try {
            builder.sign("video/mp4", input, output, signer)
        } finally {
            builder.close(); input.close(); output.close(); signer.close()
        }
        return "C2PA встроен: ${dst.name}, ${dst.length() / 1024} КБ"
    }
}
