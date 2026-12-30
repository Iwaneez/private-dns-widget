package io.github.iwaneez.privatedns

import android.Manifest
import android.content.Context
import android.os.Build
import android.util.Log
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbPairingRequiredException
import org.bouncycastle.asn1.ASN1EncodableVector
import org.bouncycastle.asn1.ASN1Encoding
import org.bouncycastle.asn1.ASN1Integer
import org.bouncycastle.asn1.DERBitString
import org.bouncycastle.asn1.DERNull
import org.bouncycastle.asn1.DERSequence
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.AlgorithmIdentifier
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo
import org.bouncycastle.asn1.x509.Time
import org.bouncycastle.asn1.x509.V3TBSCertificateGenerator
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * A minimal ADB client for the phone's own ADB daemon, reached over Wireless debugging.
 *
 * It exists for exactly one command: granting this app WRITE_SECURE_SETTINGS, the same thing
 * `adb shell pm grant` does from a computer.
 */
class LocalAdb private constructor(context: Context) : AbsAdbConnectionManager() {

    enum class GrantResult { GRANTED, NOT_PAIRED, NOT_FOUND, FAILED }

    private val key: PrivateKey
    private val cert: Certificate

    init {
        setApi(Build.VERSION.SDK_INT)
        setTimeout(10, TimeUnit.SECONDS)

        // The key identifies this app to adbd; pairing registers it, so it has to persist.
        val keyFile = File(context.filesDir, "adb_key.pk8")
        val certFile = File(context.filesDir, "adb_cert.der")
        if (keyFile.isFile && certFile.isFile) {
            key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
            cert = certFile.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
        } else {
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            key = pair.private
            cert = selfSignedCertificate(pair.public, pair.private)
            keyFile.writeBytes(key.encoded)
            certFile.writeBytes(cert.encoded)
        }
    }

    override fun getPrivateKey(): PrivateKey = key
    override fun getCertificate(): Certificate = cert
    override fun getDeviceName(): String = "private-dns-switch"

    /** Connects to the local ADB daemon and grants this app the secure-settings permission. Blocking. */
    fun grantSecureSettings(context: Context): GrantResult {
        var result = GrantResult.FAILED
        try {
            if (!connectLocal(context)) return GrantResult.NOT_FOUND
            val command = "pm grant ${context.packageName} ${Manifest.permission.WRITE_SECURE_SETTINGS}"
            openStream("shell:$command").use { stream ->
                val output = try {
                    stream.openInputStream().readBytes().decodeToString()
                } catch (e: IOException) {
                    // The stream can report its end as an error; the permission check below decides.
                    ""
                }
                if (output.isNotBlank()) Log.w(TAG, "pm grant said: ${output.trim()}")
                // Stay connected until the grant is visible, so the command is not cut short.
                val deadline = System.currentTimeMillis() + GRANT_WAIT_MS
                while (!PrivateDns.canWrite(context) && System.currentTimeMillis() < deadline) {
                    Thread.sleep(100)
                }
            }
        } catch (e: AdbPairingRequiredException) {
            result = GrantResult.NOT_PAIRED
        } catch (e: Exception) {
            Log.w(TAG, "Grant over ADB failed", e)
        } finally {
            try {
                disconnect()
            } catch (e: IOException) {
                // Nothing left to clean up.
            }
        }
        return if (PrivateDns.canWrite(context)) GrantResult.GRANTED else result
    }

    private fun connectLocal(context: Context): Boolean {
        if (isConnected) disconnect()
        // Wireless debugging listens on a random port that it announces over mDNS.
        try {
            if (connectTls(context, DISCOVERY_TIMEOUT_MS)) return true
        } catch (e: InterruptedException) {
            // Not announced (in time); fall through to the system property.
        }
        val port = tlsPortFromSystemProperty() ?: return false
        setHostAddress("127.0.0.1")
        return connect(port)
    }

    /** adbd also publishes its TLS port as a system property; not every device lets apps read it. */
    private fun tlsPortFromSystemProperty(): Int? = try {
        val process = ProcessBuilder("getprop", "service.adb.tls.port").redirectErrorStream(true).start()
        val value = process.inputStream.bufferedReader().use { it.readText() }.trim()
        process.waitFor()
        value.toIntOrNull()?.takeIf { it in 1..65535 }
    } catch (e: Exception) {
        null
    }

    companion object {
        private const val TAG = "LocalAdb"
        private const val DISCOVERY_TIMEOUT_MS = 6000L
        private const val GRANT_WAIT_MS = 5000L

        @Volatile
        private var instance: LocalAdb? = null

            fun get(context: Context): LocalAdb = instance ?: synchronized(this) {
            instance ?: LocalAdb(context.applicationContext).also { instance = it }
        }

        /** adbd only needs the certificate as a carrier for the public key, so self-signed is enough. */
        private fun selfSignedCertificate(publicKey: PublicKey, privateKey: PrivateKey): Certificate {
            val name = X500Name("CN=Private DNS Switch")
            val algorithm = AlgorithmIdentifier(PKCSObjectIdentifiers.sha256WithRSAEncryption, DERNull.INSTANCE)
            val now = System.currentTimeMillis()
            val tbs = V3TBSCertificateGenerator().apply {
                setSerialNumber(ASN1Integer(BigInteger(63, SecureRandom()).add(BigInteger.ONE)))
                setIssuer(name)
                setSubject(name)
                setStartDate(Time(Date(now - TimeUnit.DAYS.toMillis(1))))
                setEndDate(Time(Date(now + TimeUnit.DAYS.toMillis(365L * 30))))
                setSubjectPublicKeyInfo(SubjectPublicKeyInfo.getInstance(publicKey.encoded))
                setSignature(algorithm)
            }.generateTBSCertificate()
            val signature = Signature.getInstance("SHA256withRSA").run {
                initSign(privateKey)
                update(tbs.getEncoded(ASN1Encoding.DER))
                sign()
            }
            val der = DERSequence(
                ASN1EncodableVector().apply {
                    add(tbs)
                    add(algorithm)
                    add(DERBitString(signature))
                },
            ).getEncoded(ASN1Encoding.DER)
            return CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der))
        }
    }
}
