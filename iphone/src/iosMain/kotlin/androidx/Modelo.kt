package androidx.lifecycle
import android.app.Application
open class AndroidViewModel(private val laApp: Application) : ViewModel() { @Suppress("UNCHECKED_CAST") fun <T : Application> getApplication(): T = laApp as T }
