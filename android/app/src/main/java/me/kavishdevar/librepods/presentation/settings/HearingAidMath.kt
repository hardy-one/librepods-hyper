package me.kavishdevar.librepods.presentation.settings

/**
 * Pure math for the hearing-aid / transparency adjustment screens.
 *
 * The device stores independent left and right amplification values. The UI exposes an
 * average ("amplification") and a signed balance (right - left), so the conversion must be
 * exactly reversible: left = avg - diff / 2, right = avg + diff / 2.
 */
data class EarAmplificationControls(
    val netAmplification: Float,
    val balance: Float,
)

data class EarAmplifications(
    val left: Float,
    val right: Float,
)

fun splitEarAmplifications(leftAmplification: Float, rightAmplification: Float): EarAmplificationControls {
    val average = (leftAmplification + rightAmplification) / 2f
    val balance = rightAmplification - leftAmplification
    return EarAmplificationControls(netAmplification = average, balance = balance)
}

fun combineEarAmplifications(netAmplification: Float, balance: Float): EarAmplifications {
    return EarAmplifications(
        left = netAmplification - balance / 2f,
        right = netAmplification + balance / 2f,
    )
}

/**
 * Per-ear tone, conversation boost and ambient noise reduction values. Screens keep both
 * channels here so editing the primary (left) control never silently overwrites the right
 * ear values that came from the device.
 */
data class EarToneSettings(
    val leftTone: Float,
    val rightTone: Float,
    val leftConversationBoost: Boolean,
    val rightConversationBoost: Boolean,
    val leftAmbientNoiseReduction: Float,
    val rightAmbientNoiseReduction: Float,
) {
    fun withLeftTone(value: Float): EarToneSettings = copy(leftTone = value)
    fun withRightTone(value: Float): EarToneSettings = copy(rightTone = value)
    fun withLeftConversationBoost(value: Boolean): EarToneSettings = copy(leftConversationBoost = value)
    fun withRightConversationBoost(value: Boolean): EarToneSettings = copy(rightConversationBoost = value)
    fun withLeftAmbientNoiseReduction(value: Float): EarToneSettings =
        copy(leftAmbientNoiseReduction = value)
    fun withRightAmbientNoiseReduction(value: Float): EarToneSettings =
        copy(rightAmbientNoiseReduction = value)
}
