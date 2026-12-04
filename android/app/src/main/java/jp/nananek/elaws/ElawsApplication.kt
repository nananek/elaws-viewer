package jp.nananek.elaws

import android.app.Application
import jp.nananek.elaws.data.AppContainer

class ElawsApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
