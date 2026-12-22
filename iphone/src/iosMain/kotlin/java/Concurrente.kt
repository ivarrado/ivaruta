@file:Suppress("UNUSED_PARAMETER")
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package java.util.concurrent

import compat.Cerrojo
import compat.Thread
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.dispatch_async
import platform.darwin.dispatch_queue_create
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait
import platform.darwin.dispatch_time

enum class TimeUnit(val ms: Long) { MILLISECONDS(1), SECONDS(1000), MINUTES(60_000), HOURS(3_600_000), DAYS(86_400_000); fun toMillis(n: Long) = n * ms }

/** Un hilo que hace las tareas de una en una, por orden. */
class ExecutorService internal constructor(nombre: String) {
    private val cola = dispatch_queue_create("ivaruta.$nombre", null)
    fun execute(f: () -> Unit) = dispatch_async(cola) { f() }
    fun submit(f: () -> Unit): Future { val s = dispatch_semaphore_create(0); dispatch_async(cola) { f(); dispatch_semaphore_signal(s) }; return Future(s) }
    fun shutdown() {}
}
class Future internal constructor(private val s: platform.darwin.dispatch_semaphore_t) {
    fun get(n: Long, u: TimeUnit) { dispatch_semaphore_wait(s, dispatch_time(DISPATCH_TIME_NOW, u.toMillis(n) * 1_000_000)) }
}
object Executors {
    fun newSingleThreadExecutor(f: ((() -> Unit)) -> Thread = { Thread(it) }): ExecutorService = ExecutorService("tareas")
}

open class ConcurrentHashMap<K : Any, V : Any> : AbstractMutableMap<K, V>() {
    private val l = Cerrojo(); private val m = HashMap<K, V>()
    override val size: Int get() = l.con { m.size }
    override fun get(key: K): V? = l.con { m[key] }
    override fun containsKey(key: K) = l.con { m.containsKey(key) }
    override fun put(key: K, value: V): V? = l.con { m.put(key, value) }
    override fun remove(key: K): V? = l.con { m.remove(key) }
    override fun clear() = l.con { m.clear() }
    companion object { fun <T : Any> newKeySet(): MutableSet<T> = java.util.concurrent.CopyOnWriteArraySet() }
    /** Una copia: se puede recorrer mientras otros escriben */
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> get() = l.con { HashMap(m).entries }
    override val keys: MutableSet<K> get() = l.con { HashSet(m.keys) }
    override val values: MutableCollection<V> get() = l.con { ArrayList(m.values) }
}

class CopyOnWriteArraySet<E> : AbstractMutableSet<E>() {
    private val l = Cerrojo(); private var a: Set<E> = emptySet()
    override val size: Int get() = a.size
    override fun contains(element: E) = element in a
    override fun iterator(): MutableIterator<E> = a.toMutableSet().iterator()
    override fun add(element: E): Boolean = l.con { if (element in a) false else { a = a + element; true } }
}

class CopyOnWriteArrayList<E> : AbstractMutableList<E>() {
    private val l = Cerrojo(); private var a: List<E> = emptyList()
    override val size: Int get() = a.size
    override fun get(index: Int) = a[index]
    override fun iterator(): MutableIterator<E> = a.toMutableList().iterator()
    override fun add(index: Int, element: E) = l.con { a = a.toMutableList().also { it.add(index, element) } }
    override fun set(index: Int, element: E): E = l.con { val v = a[index]; a = a.toMutableList().also { it[index] = element }; v }
    override fun removeAt(index: Int): E = l.con { val v = a[index]; a = a.toMutableList().also { it.removeAt(index) }; v }
}
