package com.example.c001apk.compose.util

import com.example.c001apk.compose.util.Utils.getMD5
import org.mindrot.jbcrypt.BCrypt

/**
 * Coolapk X-App-Token v3 generation.
 *
 * Ported from KiritoXDone/c001apk v1.10.2
 * (commit 9a8bae783d1b386e1ee8c9fc0b4bbe008654eebb). That project credits the
 * protocol compatibility work to coolapk-desktop (MIT). The 100-entry pepper
 * table and the per-second token cache are kept in this object so a request
 * token always matches the X-App-Code sent in the same request.
 */
internal object TokenV3 {
    private const val APP_PREFIX = "com.coolapk.market"
    private const val ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    // Decoded once, then a 128-byte sliding window (stride 4) is base64-decoded
    // for each of the 100 entries, matching the upstream implementation.
    private const val PEPPER_TABLE =
        "VFRCVU9GUXNRMEVsTFVNa1dERWpRU0VzVXlFbUxETkFVeTFEUEZZdUl5MGlNVU01SXpCVUpGY3RNeWtoTVVRMUpTMURPU1V4TXpoUUxWTXdWMDBzSXloU01UUXNXVEZEUkZFd1EwUlZNU1FrVVMwaktTTXRKRGhZTFZRa1VqRXpLU1FzTTBCVkxUUXdVaTAwTlNNc00yQlhMVk1sSkMxRE5GbE5MQ1EwV1RFekxTUXhRMEVoTEVNbElqRXpLRmN3TXowbExpTkVWekVqUFNZdU5Ea2tMRk13Vml4VEtGa3RRemhYTEZNc1dDNGpMU1l0VTJCVFRUQTBMRkV1TXpoVExqTWhJakZETUZNc0kwQlZMQ1FrVUN3ekpTSXNJekJTTUVNOFVDeEVMU0l0STJCUUxVUW9VeTBqTEZNc0l5VWtNRlF3VmswdFJDeFlNVE1sSkM0ME5TRXdVMFJRTEZNaElpMGtOU013VTJCUUxqTmdVeXdqT0ZFc05DeFRMRU13V0N4VUxTRXRJeVJUTEROQkl5MDBKRlpOTVVNc1VEQkVKRmd0TkMwa0xEUWtXQzFETUZNeFJDa2pMVk0wVml4VE1GZ3hJeTBtTFZNeEpTMHpKRlF4TTJCUUxTUTRXVEJETUZNdUkwVWhUU3d6UEZndFJEQlJNRE5FVVMwak9GWXVKRGtsTVNRMFV6QXpOU013UkRra01UTWtWU3hVTUZRdFJDeFlNVE5GSXl4RUxGWXNJelVoTGlRMFYwMHhOQ3hWTENNMFZ5NHpKRlV4TkN4VExGUTRWeTRqWUZZeEpEVWpMVU13VXpGRFBGSXNNMEVsTERNc1ZEQTBPU011TkNrbUxFUWtWaXhFTVNKTkxUTW9VaXd6TEZjdFUwUlFMaVF3VlRGREpTVXdVeWtqTVVNaEl5MHpJU1VzSTBFak1UTXdVUzFVTkZjeFJERWxMVVF0SlM0a05GSXNJemhaVFRCVFlGRXdReVJZTFNNbElTNDBMRmdzVkRSWkxVUW9XVEJEUUZZdFJDeFdMak5FVkRCRE1Ga3RORFVsTEZRNFZTMVVKRmd3TXpSV0xEUTRVVTB3UXkwbUxVUTRXUzFUTVNNc1V5VWlNVU5BVVN4VUxGWXVJMFJVTGlNc1dERkVMRk14STJCUUxWTTBXUzRrT0Zjd00wUlhMVk1vV0MwaktGRXhMQ00wVml4VE5GQXRSRFJXTFVRbEpDMVRKRkF3TkN4Z1lB"

    private val peppers: Array<String> by lazy {
        val raw = Base64Utils.decode(PEPPER_TABLE)
        Array(100) { index ->
            val start = 128 + index * 4
            val encoded = String(raw.copyOfRange(start, start + 128), Charsets.US_ASCII)
            String(Base64Utils.decode(encoded), Charsets.UTF_8)
        }
    }

    private data class CachedToken(
        val device: String,
        val appCode: Int,
        val timestamp: Long,
        val token: String,
    )

    @Volatile
    private var cachedDeviceMd5: Pair<String, String>? = null

    @Volatile
    private var cachedToken: CachedToken? = null

    internal fun pepperAt(index: Int): String = peppers[index]

    private fun deviceMd5(device: String): String {
        cachedDeviceMd5?.let { (cachedDevice, hash) ->
            if (cachedDevice == device) return hash
        }
        val hash = device.getMD5()
        cachedDeviceMd5 = device to hash
        return hash
    }

    private fun padded(value: String): String =
        Base64Utils.encode(value.toByteArray(Charsets.UTF_8))

    private fun encoded(value: String): String = padded(value).trimEnd('=')

    private fun isValidSalt(salt: String): Boolean {
        if (salt.length != 22) return false
        for (char in salt) {
            val valid = (char in 'a'..'z') || (char in 'A'..'Z') ||
                (char in '0'..'9') || char == '.' || char == '/'
            if (!valid) return false
        }
        return true
    }

    fun create(
        device: String,
        appCode: Int = 2604201,
        timestamp: Long = System.currentTimeMillis() / 1000,
    ): String {
        cachedToken?.let { cached ->
            if (cached.timestamp == timestamp && cached.appCode == appCode &&
                cached.device == device
            ) {
                return cached.token
            }
        }
        val hashedDevice = deviceMd5(device)
        for (offset in 0..15) {
            val time = timestamp + offset
            val segment = peppers[Math.floorMod(time + appCode, 100L).toInt()]
            val plain = "$APP_PREFIX&$segment&$hashedDevice&$time&$appCode"
            val password = padded(plain).getMD5()
            val source = encoded("${time.toString(16)}/${plain.getMD5()}").take(22)
            val salt = source.take(21) +
                ALPHABET[Math.floorMod(ALPHABET.indexOf(source[21]) - 5, 64)]
            if (!isValidSalt(salt)) continue
            val hash = BCrypt.hashpw(password, "\$2a\$04\$$salt").replaceRange(0, 3, "\$2y")
            val token = "v3${encoded(hash)}"
            cachedToken = CachedToken(device, appCode, timestamp, token)
            return token
        }
        error("无法生成请求签名，请检查系统时间")
    }
}
