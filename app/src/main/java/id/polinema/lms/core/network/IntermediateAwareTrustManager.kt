package id.polinema.lms.core.network

import java.io.InputStream
import java.security.KeyStore
import java.security.cert.CertPathBuilder
import java.security.cert.CertStore
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.CollectionCertStoreParameters
import java.security.cert.PKIXBuilderParameters
import java.security.cert.TrustAnchor
import java.security.cert.X509CertSelector
import java.security.cert.X509Certificate
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * TrustManager komposit: verifikasi sistem dulu; hanya bila gagal (mis. server kampus mengirim
 * rantai tidak lengkap tanpa intermediate), coba bangun ulang jalur PKIX memakai intermediate CA
 * yang dibundel (`res/raw/polinema_intermediates.pem`).
 *
 * Keamanan: intermediate **bukan** trust anchor. Jalur tetap harus berujung di root CA sistem
 * ([delegate].acceptedIssuers), sertifikat leaf wajib berlaku & ber-EKU serverAuth, dan verifikasi
 * hostname tetap dilakukan OkHttp. Tidak ada mode "trust all".
 */
class IntermediateAwareTrustManager(
    private val delegate: X509TrustManager,
    private val intermediates: List<X509Certificate>,
) : X509TrustManager {

    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) {
        delegate.checkClientTrusted(chain, authType)
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
        try {
            delegate.checkServerTrusted(chain, authType)
        } catch (original: CertificateException) {
            if (chain.isEmpty() || intermediates.isEmpty()) throw original
            try {
                verifyWithBundledIntermediates(chain)
            } catch (fallbackError: Exception) {
                original.addSuppressed(fallbackError)
                throw original
            }
        }
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = delegate.acceptedIssuers

    private fun verifyWithBundledIntermediates(chain: Array<out X509Certificate>) {
        val leaf = chain[0]
        leaf.checkValidity()
        val eku = leaf.extendedKeyUsage
        if (eku != null && SERVER_AUTH_OID !in eku && ANY_EKU_OID !in eku) {
            throw CertificateException("Sertifikat server tidak untuk TLS serverAuth")
        }
        val anchors = delegate.acceptedIssuers.mapTo(HashSet()) { TrustAnchor(it, null) }
        if (anchors.isEmpty()) throw CertificateException("Tidak ada root CA sistem")
        val params = PKIXBuilderParameters(anchors, X509CertSelector().apply { certificate = leaf }).apply {
            isRevocationEnabled = false
            addCertStore(
                CertStore.getInstance(
                    "Collection",
                    CollectionCertStoreParameters(chain.toList() + intermediates),
                ),
            )
        }
        CertPathBuilder.getInstance("PKIX").build(params)
    }

    companion object {
        private const val SERVER_AUTH_OID = "1.3.6.1.5.5.7.3.1"
        private const val ANY_EKU_OID = "2.5.29.37.0"

        fun systemDefault(): X509TrustManager {
            val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            factory.init(null as KeyStore?)
            return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
        }

        fun parsePem(input: InputStream): List<X509Certificate> = input.use { stream ->
            CertificateFactory.getInstance("X.509").generateCertificates(stream)
                .filterIsInstance<X509Certificate>()
                .filter { it.basicConstraints >= 0 } // hanya sertifikat CA
        }
    }
}
