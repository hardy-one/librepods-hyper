package me.kavishdevar.librepods.billing

import android.content.Context

class PlayBillingProvider(context: Context) : BillingProvider by FOSSBillingProvider(context)
