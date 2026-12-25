package vn.canhan.xemtrenxe

import android.app.Application
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        NewPipe.init(
            HttpDownloader(),
            Localization("vi", "VN"),
            ContentCountry("VN")
        )
        Settings.load(this)
        Library.load(this)
        WeatherService.init(this)
    }
}
