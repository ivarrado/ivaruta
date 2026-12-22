@file:Suppress("UNUSED_PARAMETER")
package coil

import android.content.Context
/** La app de Android dice cómo quiere las imágenes; en el iPhone se aplica lo mismo en [compat.App]. */
class ImageLoader private constructor() { class Builder(c: Context) { fun okHttpClient(f: () -> okhttp3.OkHttpClient) = this; fun crossfade(si: Boolean) = this; fun respectCacheHeaders(si: Boolean) = this; fun build() = ImageLoader() } }
interface ImageLoaderFactory { fun newImageLoader(): ImageLoader }
