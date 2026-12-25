package com.anodomino.lifemino.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.content.edit
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.anodomino.lifemino.core.Crypto
import com.anodomino.lifemino.core.QuoteTopic
import com.anodomino.lifemino.core.QuranLanguage
import java.security.KeyStore
import java.time.Instant
import java.util.Currency
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.*

/** Settings that travel with a backup. */
class Settings(private val db: Db, scope: CoroutineScope) {
    class Values(private val map: Map<String, String>) {
        val name get() = map["name"].orEmpty()
        val currency get() = map["currency"] ?: runCatching { Currency.getInstance(Locale.getDefault()).currencyCode }.getOrNull() ?: "USD"
        val theme get() = map["theme"] ?: "system"
        val onboarded get() = map["onboarded"] == "1"
        val showMoney get() = map["money"] != "0"
        val showLearn get() = map["learn"] != "0"
        val showFilms get() = map["films"] != "0"
        val showBooks get() = map["books"] != "0"
        /** How a book looks: the size of the letters, and light, sepia or dark paper. */
        val readSize get() = map["readSize"]?.toIntOrNull()?.coerceIn(14, 32) ?: 19
        val readPaper get() = map["readPaper"] ?: "app"
        /** On until someone switches it off. Version 1.0.0 had another name for this and was off by default. */
        val showReflect get() = map["prayer"] != "0"
        val quoteTopics get() = map["quoteTopics"]?.split(',')?.mapNotNull { id -> QuoteTopic.entries.firstOrNull { it.id == id } }?.ifEmpty { null } ?: QuoteTopic.usual(map["scripture"] == "1")
        val quranLanguage get() = QuranLanguage.of(map["quranLanguage"])
        val hiddenQuotes get() = map["hiddenQuotes"].orEmpty().split(',').filter { it.isNotEmpty() }.toSet()
        /** Null while the list was never changed. */
        val categories get() = map["categories"]?.split('\n')?.filter { it.isNotBlank() }
        /** Whether new questions may be fetched. */
        val learnOnline get() = map["learnOnline"] != "0"
        /** The days on which the daily questions were answered, with the number of right answers. */
        val learnDays get() = map["learnDays"].orEmpty().split(',').filter { '=' in it }.associate { it.substringBefore('=') to (it.substringAfter('=').toIntOrNull() ?: 0) }
        /** Minutes after midnight, or null when switched off. */
        val eveningMinute get() = map["evening"]?.toIntOrNull()
        val reviewMinute get() = map["review"]?.toIntOrNull()
        val newCardsPerDay get() = map["newCards"]?.toIntOrNull() ?: 10
        val longestInterval get() = map["longestInterval"]?.toIntOrNull() ?: 365
        val moneyOnWidget get() = map["moneyWidget"] == "1"
        override fun equals(other: Any?) = other is Values && other.map == map
        override fun hashCode() = map.hashCode()
    }

    /** Null until the first answer from the database. */
    val values: StateFlow<Values?> = db.settings().all().map<_, Values?> { list -> Values(list.associate { it.name to it.value }) }
        .catch { emit(null) }.stateIn(scope, SharingStarted.Eagerly, null)

    suspend fun now() = Values(db.settings().list().associate { it.name to it.value })
    suspend fun set(name: String, value: String?) = if (value == null) db.settings().delete(name) else db.settings().save(Setting(name, value))
}

/** Settings that belong to this phone only. They are not part of any backup. */
class LocalSettings(context: Context) {
    private val prefs = context.getSharedPreferences("local", Context.MODE_PRIVATE)

    var diaryLocked: Boolean by flag("diaryLock")
    /** Whether the widget may show the diary's words. */
    var memoryOnWidget: Boolean by flag("memoryWidget")
    /** Whether the question about exact times was asked. It is asked only once. */
    var askedExact: Boolean by flag("askedExact")
    var remindersSince: Long
        get() = prefs.getLong("remindersSince", 0L); set(value) = prefs.edit { putLong("remindersSince", value) }
    var lastBackup: Instant?
        get() = moment("lastBackup"); set(value) = prefs.edit { putLong("lastBackup", value?.toEpochMilli() ?: 0) }
    var lastMediaBackup: Instant?
        get() = moment("lastMediaBackup"); set(value) = prefs.edit { putLong("lastMediaBackup", value?.toEpochMilli() ?: 0) }
    var mediaFolder: String?
        get() = prefs.getString("mediaFolder", null); set(value) = prefs.edit { putString("mediaFolder", value) }

    var tmdbKey: String?
        get() = prefs.getString("tmdbKey", null)?.let(Secret::open); set(value) = prefs.edit { if (value == null) remove("tmdbKey") else putString("tmdbKey", Secret.lock(value)) }

    private fun moment(name: String) = prefs.getLong(name, 0L).takeIf { it > 0 }?.let(Instant::ofEpochMilli)
    private fun flag(name: String) = object : kotlin.properties.ReadWriteProperty<Any?, Boolean> {
        override fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>) = prefs.getBoolean(name, false)
        override fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: Boolean) = prefs.edit { putBoolean(name, value) }
    }
}

/** Text locked with a key that cannot leave this phone. */
private object Secret {
    private const val ALIAS = "lifemino-secrets"
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }
    fun lock(text: String): String = Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, key()); Crypto.base64(iv) + ":" + Crypto.base64(doFinal(text.encodeToByteArray())) }
    fun open(text: String): String? = runCatching {
        val (iv, data) = text.split(":").map(Crypto::unbase64)
        Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)); doFinal(data).decodeToString() }
    }.getOrNull()
}

/** Whether the diary may be seen right now. It locks again when the app is left. */
class DiaryLock(private val local: LocalSettings) {
    val enabled = MutableStateFlow(local.diaryLocked)
    private val unlocked = MutableStateFlow(false)
    val open: Flow<Boolean> = combine(enabled, unlocked) { on, free -> !on || free }
    val isOpen get() = !enabled.value || unlocked.value
    /** While the camera or a file picker started from the diary is in front, it stays open. */
    var expectingReturn = false

    fun setEnabled(on: Boolean) { local.diaryLocked = on; enabled.value = on; unlocked.value = true }
    fun unlock() { unlocked.value = true }

    fun watch() {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) { if (expectingReturn) expectingReturn = false else unlocked.value = false }
            })
        }
    }
}
