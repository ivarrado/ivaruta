package androidx.compose.ui.text.font
fun Font(resId: Int, weight: FontWeight): Font = androidx.compose.ui.text.platform.Font("res$resId", compat.Recursos.bytes(resId), weight)
