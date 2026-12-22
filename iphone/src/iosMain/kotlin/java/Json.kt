package org.json
object JSONObject { fun quote(s: String): String = kotlinx.serialization.json.JsonPrimitive(s).toString() }
