package java.text

import java.util.Date
import java.util.Locale
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSString
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.decomposedStringWithCanonicalMapping

class SimpleDateFormat(patron: String, l: Locale) {
    private val f = NSDateFormatter().apply { locale = NSLocale(l.identificador); dateFormat = patron }
    fun format(d: Date): String = f.stringFromDate(NSDate.dateWithTimeIntervalSince1970(d.time / 1000.0))
}

object Normalizer {
    enum class Form { NFD }
    @Suppress("CAST_NEVER_SUCCEEDS", "UNUSED_PARAMETER")
    fun normalize(s: String, f: Form): String = (s as NSString).decomposedStringWithCanonicalMapping
}
