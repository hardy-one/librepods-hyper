package me.kavishdevar.librepods.presentation.viewmodel

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.BuildConfig
import me.kavishdevar.librepods.billing.BillingManager
import me.kavishdevar.librepods.presentation.settings.computeEffectivePremium

data class PurchaseUiState(
    val isPremium: Boolean = false,
    val price: String = ""
)

class PurchaseViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(PurchaseUiState())
    val uiState = _uiState.asStateFlow()

    private val sharedPreferences =
        application.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private var playBillingPremium = false

    private val premiumPrefListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "foss_upgraded" || key == "premium_expiry_time") {
                updatePremium()
            }
        }

    init {
        updatePremium()
        observeBilling()
        sharedPreferences.registerOnSharedPreferenceChangeListener(premiumPrefListener)
    }

    override fun onCleared() {
        sharedPreferences.unregisterOnSharedPreferenceChangeListener(premiumPrefListener)
        super.onCleared()
    }

    private fun updatePremium() {
        val status = computeEffectivePremium(
            fossUpgraded = sharedPreferences.getBoolean("foss_upgraded", false),
            expiryMillis = sharedPreferences.getLong("premium_expiry_time", 0L),
            playBillingPremium = playBillingPremium,
            playBuild = BuildConfig.PLAY_BUILD,
            nowMillis = System.currentTimeMillis(),
        )
        if (status.clearExpiredPremium) {
            sharedPreferences.edit {
                me.kavishdevar.librepods.presentation.settings.expiredPremiumKeysToRemove(BuildConfig.PLAY_BUILD)
                    .forEach { key -> remove(key) }
            }
        }
        status.persistExpiryMillis?.let { expiry ->
            sharedPreferences.edit { putLong("premium_expiry_time", expiry) }
        }
        _uiState.update { it.copy(isPremium = status.isPremium) }
    }

    private fun observeBilling() {
        viewModelScope.launch {
            BillingManager.provider.isPremium.collect { premium ->
                playBillingPremium = premium
                updatePremium()
            }
        }
        viewModelScope.launch {
            BillingManager.provider.price.collect { price ->
                _uiState.update { it.copy(price = price) }
            }
        }
    }

    fun purchase(context: Context) {
        BillingManager.provider.purchase(context as Activity)
    }

    fun restorePurchases() {
        BillingManager.provider.restorePurchases()
    }
}
