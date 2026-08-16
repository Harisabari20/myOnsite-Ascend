package store

import model.StoredEvent

class EventStore {
    private val eventsById = linkedMapOf<String, StoredEvent>()

    @Synchronized
    fun store(event: StoredEvent): Boolean {
        if (eventsById.containsKey(event.id)) {
            return false
        }
        eventsById[event.id] = event
        return true
    }

    @Synchronized fun getById(id: String): StoredEvent? = eventsById[id]

    @Synchronized
    fun getAllForUser(userId: String): List<StoredEvent> =
            eventsById
                    .values
                    .filter { it.userId == userId }
                    .sortedWith(compareBy<StoredEvent> { it.timestamp }.thenBy { it.id })

    @Synchronized
    fun getByIds(ids: Collection<String>): List<StoredEvent> =
            ids.distinct()
                    .mapNotNull { eventsById[it] }
                    .sortedWith(compareBy<StoredEvent> { it.timestamp }.thenBy { it.id })

    @Synchronized
    fun allEvents(): List<StoredEvent> =
            eventsById
                    .values
                    .toList()
                    .sortedWith(compareBy<StoredEvent> { it.timestamp }.thenBy { it.id })

    @Synchronized
    fun clear() {
        eventsById.clear()
    }

    @Synchronized fun size(): Int = eventsById.size

    @Synchronized fun contains(id: String): Boolean = eventsById.containsKey(id)
}
