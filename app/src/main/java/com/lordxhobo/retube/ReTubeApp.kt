package com.lordxhobo.retube

import android.app.Application
import com.lordxhobo.retube.data.Account
import com.lordxhobo.retube.data.Http
import com.lordxhobo.retube.data.NewPipeDownloader
import com.lordxhobo.retube.data.Prefs
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale

class ReTubeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        val locale = Locale.getDefault()
        val country = locale.country.ifBlank { "US" }
        NewPipe.init(
            NewPipeDownloader(Http.client),
            Localization(locale.language.ifBlank { "en" }, country),
            ContentCountry(country)
        )
        Account.load()
    }
}
