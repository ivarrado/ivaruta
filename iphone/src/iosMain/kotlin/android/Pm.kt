package android.content.pm
class ActivityInfo(val packageName: String)
class ResolveInfo(val activityInfo: ActivityInfo)
@Suppress("UNUSED_PARAMETER")
object PackageManager { const val MATCH_ALL = 0; const val MATCH_DEFAULT_ONLY = 0; fun queryIntentActivities(i: android.content.Intent, f: Int): List<ResolveInfo> = emptyList(); fun resolveActivity(i: android.content.Intent, f: Int): ResolveInfo? = null; const val PERMISSION_GRANTED = 0; const val PERMISSION_DENIED = -1 }
object ServiceInfo { const val FOREGROUND_SERVICE_TYPE_LOCATION = 8 }
