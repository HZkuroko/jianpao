package app.jianpao.fitness

import java.time.LocalDate

data class FitnessItem(
    val id: String,
    val name: String,
    val targetSets: Int,
)

data class FitnessState(
    val items: List<FitnessItem>,
    val setsDone: Map<String, Int>,
    val baselineDays: Int,
    val trackedDays: Int,
    val currentDayCounted: Boolean,
    val lastActiveDayKey: String,
) {
    val totalDays: Int
        get() = baselineDays.coerceAtLeast(0) + trackedDays.coerceAtLeast(0)

    val doneItems: Int
        get() = items.count { doneFor(it) >= it.targetSets }

    val totalItems: Int
        get() = items.size

    val doneSets: Int
        get() = items.sumOf { doneFor(it) }

    val totalSets: Int
        get() = items.sumOf { it.targetSets }

    val allDone: Boolean
        get() = items.isNotEmpty() && doneItems == items.size

    fun doneFor(item: FitnessItem): Int {
        return (setsDone[item.id] ?: 0).coerceIn(0, item.targetSets)
    }
}

enum class FitnessEvent {
    NONE,
    INCREMENTED,
    ALREADY_FULL,
    DECREMENTED,
    ALREADY_ZERO,
    DAY_COMPLETED,
    DAY_REVERTED,
}

object FitnessPlan {
    const val MIN_TARGET = 1
    const val MAX_TARGET = 20
    const val MAX_BASELINE_DAYS = 100_000

    fun todayKey(): String = LocalDate.now().toString()

    fun defaultItems(): List<FitnessItem> = listOf(
        FitnessItem("bulgarian_squat", "保加利亚深蹲", 2),
        FitnessItem("pull_up", "引体向上", 2),
        FitnessItem("push_up", "俯卧撑", 3),
        FitnessItem("archer_row", "弹力带弓箭手划船", 3),
        FitnessItem("shoulder_press", "弹力带肩上推举", 3),
        FitnessItem("bicep_curl", "弹力带二头弯举", 3),
        FitnessItem("glute_bridge", "臀桥 / 三点支撑、bird-dog", 2),
        FitnessItem("crab_walk", "弹力带侧向螃蟹步 / 单腿台阶提胯", 3),
        FitnessItem("crunch", "卷腹", 2),
        FitnessItem("neck_band", "弹力带颈部专项", 3),
        FitnessItem("posture_clip", "日常背夹", 1),
    )

    fun rolloverIfNewDay(state: FitnessState, todayKey: String): FitnessState {
        if (state.lastActiveDayKey.isEmpty()) {
            return state.copy(lastActiveDayKey = todayKey)
        }
        if (state.lastActiveDayKey == todayKey) {
            return state
        }
        return state.copy(
            setsDone = emptyMap(),
            currentDayCounted = false,
            lastActiveDayKey = todayKey,
        )
    }

    fun increment(state: FitnessState, itemId: String, todayKey: String): Pair<FitnessState, FitnessEvent> {
        val current = rolloverIfNewDay(state, todayKey)
        val item = current.items.find { it.id == itemId } ?: return current to FitnessEvent.NONE
        val before = current.doneFor(item)
        if (before >= item.targetSets) {
            return current to FitnessEvent.ALREADY_FULL
        }
        val nextSets = current.setsDone.toMutableMap()
        nextSets[itemId] = before + 1
        val updated = current.copy(setsDone = nextSets, lastActiveDayKey = todayKey)
        return syncCompletion(updated, FitnessEvent.INCREMENTED)
    }

    fun decrement(state: FitnessState, itemId: String, todayKey: String): Pair<FitnessState, FitnessEvent> {
        val current = rolloverIfNewDay(state, todayKey)
        val item = current.items.find { it.id == itemId } ?: return current to FitnessEvent.NONE
        val before = current.doneFor(item)
        if (before <= 0) {
            return current to FitnessEvent.ALREADY_ZERO
        }
        val nextSets = current.setsDone.toMutableMap()
        val after = before - 1
        if (after == 0) {
            nextSets.remove(itemId)
        } else {
            nextSets[itemId] = after
        }
        val updated = current.copy(setsDone = nextSets, lastActiveDayKey = todayKey)
        return syncCompletion(updated, FitnessEvent.DECREMENTED)
    }

    fun resetCurrent(state: FitnessState, todayKey: String): FitnessState {
        val current = rolloverIfNewDay(state, todayKey)
        val nextTracked = if (current.currentDayCounted) {
            (current.trackedDays - 1).coerceAtLeast(0)
        } else {
            current.trackedDays
        }
        return current.copy(
            setsDone = emptyMap(),
            trackedDays = nextTracked,
            currentDayCounted = false,
            lastActiveDayKey = todayKey,
        )
    }

    fun updateItems(state: FitnessState, rawItems: List<FitnessItem>, todayKey: String): FitnessState? {
        val current = rolloverIfNewDay(state, todayKey)
        val cleaned = rawItems.mapNotNull { item ->
            val name = item.name.trim()
            if (name.isEmpty()) {
                null
            } else {
                FitnessItem(
                    id = item.id.ifBlank { "ex_${name.hashCode()}" },
                    name = name,
                    targetSets = item.targetSets.coerceIn(MIN_TARGET, MAX_TARGET),
                )
            }
        }
        if (cleaned.isEmpty()) return null
        val clampedSets = buildMap {
            for (item in cleaned) {
                val prev = current.setsDone[item.id] ?: 0
                val clamped = prev.coerceIn(0, item.targetSets)
                if (clamped > 0) put(item.id, clamped)
            }
        }
        val updated = current.copy(
            items = cleaned,
            setsDone = clampedSets,
            lastActiveDayKey = todayKey,
        )
        return syncCompletion(updated, FitnessEvent.NONE).first
    }

    fun parseDays(text: String): Int? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return 0
        val parsed = trimmed.toIntOrNull() ?: return null
        return if (parsed in 0..MAX_BASELINE_DAYS) parsed else null
    }

    fun encodeItems(items: List<FitnessItem>): String {
        return items.joinToString("\n") { item ->
            "${escapeField(item.id)}\t${escapeField(item.name)}\t${item.targetSets.coerceIn(MIN_TARGET, MAX_TARGET)}"
        }
    }

    fun decodeItems(raw: String?): List<FitnessItem> {
        if (raw.isNullOrBlank()) return defaultItems()
        val parsed = raw.lineSequence().mapNotNull { line ->
            if (line.isBlank()) return@mapNotNull null
            val parts = line.split('\t')
            if (parts.size < 3) return@mapNotNull null
            val id = unescapeField(parts[0]).trim()
            val name = unescapeField(parts[1]).trim()
            val target = parts[2].trim().toIntOrNull()?.coerceIn(MIN_TARGET, MAX_TARGET) ?: return@mapNotNull null
            if (id.isEmpty() || name.isEmpty()) null else FitnessItem(id, name, target)
        }.toList()
        return parsed.ifEmpty { defaultItems() }
    }

    fun encodeSets(sets: Map<String, Int>): String {
        return sets.entries
            .filter { it.value > 0 }
            .joinToString("\n") { (id, count) -> "${escapeField(id)}\t$count" }
    }

    fun decodeSets(raw: String?): Map<String, Int> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, Int>()
        for (line in raw.lineSequence()) {
            if (line.isBlank()) continue
            val parts = line.split('\t')
            if (parts.size < 2) continue
            val id = unescapeField(parts[0]).trim()
            val count = parts[1].trim().toIntOrNull() ?: continue
            if (id.isNotEmpty() && count > 0) result[id] = count
        }
        return result
    }

    private fun syncCompletion(state: FitnessState, fallback: FitnessEvent): Pair<FitnessState, FitnessEvent> {
        return when {
            state.allDone && !state.currentDayCounted -> {
                state.copy(
                    currentDayCounted = true,
                    trackedDays = state.trackedDays + 1,
                ) to FitnessEvent.DAY_COMPLETED
            }
            !state.allDone && state.currentDayCounted -> {
                state.copy(
                    currentDayCounted = false,
                    trackedDays = (state.trackedDays - 1).coerceAtLeast(0),
                ) to FitnessEvent.DAY_REVERTED
            }
            else -> state to fallback
        }
    }

    private fun escapeField(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\t", "\\t")
            .replace("\n", "\\n")
            .replace("\r", "")
    }

    private fun unescapeField(value: String): String {
        val out = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    't' -> { out.append('\t'); i += 2 }
                    'n' -> { out.append('\n'); i += 2 }
                    '\\' -> { out.append('\\'); i += 2 }
                    else -> { out.append(ch); i += 1 }
                }
            } else {
                out.append(ch)
                i += 1
            }
        }
        return out.toString()
    }
}
