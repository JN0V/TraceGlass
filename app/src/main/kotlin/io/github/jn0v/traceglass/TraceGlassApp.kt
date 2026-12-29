package io.github.jn0v.traceglass

import android.app.Application
import io.github.jn0v.traceglass.core.camera.di.cameraModule
import io.github.jn0v.traceglass.core.cv.di.cvModule
import io.github.jn0v.traceglass.core.session.di.sessionModule
import io.github.jn0v.traceglass.feature.onboarding.di.onboardingModule
import io.github.jn0v.traceglass.feature.timelapse.di.timelapseModule
import io.github.jn0v.traceglass.feature.tracing.di.tracingModule
import io.github.jn0v.traceglass.feature.update.AppVersion
import io.github.jn0v.traceglass.feature.update.di.updateModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class TraceGlassApp : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@TraceGlassApp)
            modules(
                cameraModule, cvModule, sessionModule, onboardingModule, tracingModule, timelapseModule,
                updateModule(installed = AppVersion.ofBuild(BuildConfig.VERSION_NAME, BuildConfig.DEBUG))
            )
        }
    }
}
