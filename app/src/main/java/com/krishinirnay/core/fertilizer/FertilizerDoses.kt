package com.krishinirnay.core.fertilizer

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** The cited dose table from the app's own files, read once. */
@Singleton
class FertilizerDoses @Inject constructor(@ApplicationContext context: Context) {
    val rows: List<FertilizerDose> by lazy {
        context.assets.open("data/fertilizer_doses.csv").bufferedReader().use { FertilizerTable.parse(it.readText()) }
    }
}
