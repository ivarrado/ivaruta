package org.osmdroid.events
import org.osmdroid.util.GeoPoint
class ScrollEvent; class ZoomEvent
interface MapListener { fun onScroll(event: ScrollEvent?): Boolean; fun onZoom(event: ZoomEvent?): Boolean }
interface MapEventsReceiver { fun singleTapConfirmedHelper(p: GeoPoint): Boolean; fun longPressHelper(p: GeoPoint): Boolean }
