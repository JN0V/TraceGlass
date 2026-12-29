package io.github.jn0v.traceglass.feature.update.di

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import io.github.jn0v.traceglass.feature.update.AppVersion
import io.github.jn0v.traceglass.feature.update.DataStoreUpdateRepository
import io.github.jn0v.traceglass.feature.update.GitHubLatestReleaseSource
import io.github.jn0v.traceglass.feature.update.LatestReleaseSource
import io.github.jn0v.traceglass.feature.update.UpdateChecker
import io.github.jn0v.traceglass.feature.update.UpdateRepository
import io.github.jn0v.traceglass.feature.update.UpdateViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

private val Context.updateDataStore by preferencesDataStore(name = "update_prefs")

/** @param installed the version of this build, null when it was not released: it then never asks. */
fun updateModule(installed: AppVersion?) = module {
    single<UpdateRepository> { DataStoreUpdateRepository(get<Context>().updateDataStore) }
    single<LatestReleaseSource> { GitHubLatestReleaseSource() }
    single { UpdateChecker(installed = installed, source = get(), repository = get()) }
    viewModel { UpdateViewModel(get()) }
}
