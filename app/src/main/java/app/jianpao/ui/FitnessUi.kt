package app.jianpao.ui

import android.text.Editable
import android.text.TextWatcher
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import app.jianpao.JianPaoApp
import app.jianpao.MainActivity
import app.jianpao.R
import app.jianpao.databinding.ItemFitnessBinding
import app.jianpao.databinding.ItemFitnessEditBinding
import app.jianpao.databinding.ScreenFitnessBinding
import app.jianpao.fitness.FitnessEvent
import app.jianpao.fitness.FitnessItem
import app.jianpao.fitness.FitnessPlan
import app.jianpao.fitness.FitnessState
import kotlin.math.roundToInt

class FitnessUi(
    private val activity: MainActivity,
    private val binding: ScreenFitnessBinding,
) {
    private val app = activity.application as JianPaoApp
    private var state: FitnessState = app.settings.fitnessState()
    private var editing = false
    private val draft = mutableListOf<MutableDraftItem>()

    private data class MutableDraftItem(
        val id: String,
        var name: String,
        var targetSets: Int,
    )

    fun bind() {
        state = app.settings.fitnessState()
        binding.backButton.setOnClickListener {
            if (editing) {
                editing = false
                render()
            } else {
                activity.showHome()
            }
        }
        binding.editPlanButton.setOnClickListener {
            if (!editing) {
                draft.clear()
                draft.addAll(state.items.map { MutableDraftItem(it.id, it.name, it.targetSets) })
                editing = true
                render()
            } else {
                saveEdit()
            }
        }
        binding.resetButton.setOnClickListener {
            if (editing) {
                draft.clear()
                draft.addAll(FitnessPlan.defaultItems().map { MutableDraftItem(it.id, it.name, it.targetSets) })
                renderEditList()
                activity.toast(activity.getString(R.string.fitness_restored_default_toast))
            } else {
                activity.confirmResetFitness(state.currentDayCounted) {
                    state = FitnessPlan.resetCurrent(state, FitnessPlan.todayKey())
                    app.settings.saveFitnessState(state)
                    app.session.bumpData()
                    render()
                    activity.toast(activity.getString(R.string.fitness_reset_done_toast))
                }
            }
        }
        binding.addExerciseButton.setOnClickListener {
            val newId = "custom_${System.currentTimeMillis()}_${draft.size}"
            draft.add(MutableDraftItem(newId, "", 3))
            renderEditList()
        }
        render()
    }

    fun unbind() {
        binding.exerciseList.removeAllViews()
    }

    fun handleBack(): Boolean {
        if (editing) {
            editing = false
            render()
            return true
        }
        return false
    }

    private fun render() {
        if (editing) {
            binding.editPlanButton.setText(R.string.fitness_done_edit)
            binding.resetButton.setText(R.string.fitness_restore_default)
            binding.resetButton.setTextColor(ContextCompat.getColor(activity, R.color.primary))
            binding.progressCard.visibility = View.GONE
            binding.addExerciseButton.visibility = View.VISIBLE
            renderEditList()
            return
        }

        binding.editPlanButton.setText(R.string.fitness_edit)
        binding.resetButton.setText(R.string.fitness_reset)
        binding.resetButton.setTextColor(ContextCompat.getColor(activity, R.color.stop))
        binding.progressCard.visibility = View.VISIBLE
        binding.addExerciseButton.visibility = View.GONE

        renderProgress()
        renderCheckList()
    }

    private fun renderProgress() {
        binding.progressItemsText.text = activity.getString(
            R.string.fitness_progress_items,
            state.doneItems,
            state.totalItems,
        )
        binding.progressSetsText.text = activity.getString(
            R.string.fitness_progress_sets,
            state.doneSets,
            state.totalSets,
        )
        val pct = if (state.totalSets > 0) {
            ((state.doneSets.toFloat() / state.totalSets.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
        } else {
            0
        }
        binding.progressBar.progress = pct

        val allDone = state.allDone
        binding.progressCard.setCardBackgroundColor(
            ContextCompat.getColor(activity, if (allDone) R.color.done_bg else R.color.card),
        )
        binding.progressCard.strokeColor = ContextCompat.getColor(
            activity,
            if (allDone) R.color.done_line else R.color.line,
        )
        binding.progressHint.setText(if (allDone) R.string.fitness_hint_done else R.string.fitness_hint)
        binding.progressHint.setTextColor(
            ContextCompat.getColor(activity, if (allDone) R.color.primary else R.color.muted),
        )
    }

    private fun renderCheckList() {
        binding.exerciseList.removeAllViews()
        val density = activity.resources.displayMetrics.density
        val dotSize = (8 * density).roundToInt()
        val dotGap = (4 * density).roundToInt()

        for ((index, item) in state.items.withIndex()) {
            val row = ItemFitnessBinding.inflate(activity.layoutInflater, binding.exerciseList, true)
            val done = state.doneFor(item)
            val completed = done >= item.targetSets

            row.itemCard.setCardBackgroundColor(
                ContextCompat.getColor(activity, if (completed) R.color.done_bg else R.color.card),
            )
            row.itemCard.strokeColor = ContextCompat.getColor(
                activity,
                if (completed) R.color.done_line else R.color.line,
            )

            row.itemIndex.text = if (completed) "✓" else (index + 1).toString()
            row.itemIndex.setBackgroundResource(
                if (completed) R.drawable.bg_circle_done else R.drawable.bg_circle_idle,
            )
            row.itemIndex.setTextColor(
                ContextCompat.getColor(activity, if (completed) R.color.onPrimary else R.color.muted),
            )

            row.itemName.text = item.name
            row.itemName.setTextColor(
                ContextCompat.getColor(activity, if (completed) R.color.primary else R.color.ink),
            )

            row.itemSets.text = "$done / ${item.targetSets}"
            row.itemSets.setBackgroundResource(
                if (completed) R.drawable.bg_badge_done else R.drawable.bg_badge_idle,
            )
            row.itemSets.setTextColor(
                ContextCompat.getColor(activity, if (completed) R.color.onPrimary else R.color.ink),
            )

            row.itemDots.removeAllViews()
            if (item.targetSets <= 8) {
                row.itemDots.visibility = View.VISIBLE
                for (i in 0 until item.targetSets) {
                    val dot = View(activity)
                    val lp = LinearLayout.LayoutParams(dotSize, dotSize)
                    if (i > 0) lp.marginStart = dotGap
                    dot.layoutParams = lp
                    dot.setBackgroundResource(
                        if (i < done) R.drawable.bg_dot_filled else R.drawable.bg_dot_idle,
                    )
                    row.itemDots.addView(dot)
                }
            } else {
                row.itemDots.visibility = View.GONE
            }

            row.itemCard.setOnClickListener { onTapItem(item) }
            row.itemCard.setOnLongClickListener { view ->
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onLongPressItem(item)
                true
            }
        }
    }

    private fun renderEditList() {
        binding.exerciseList.removeAllViews()
        for ((index, item) in draft.withIndex()) {
            val row = ItemFitnessEditBinding.inflate(activity.layoutInflater, binding.exerciseList, true)
            row.editIndex.text = (index + 1).toString()
            row.editNameInput.setText(item.name)
            row.editNameInput.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    item.name = s?.toString().orEmpty()
                }
            })

            row.targetValue.text = item.targetSets.toString()
            row.decTargetButton.setOnClickListener {
                if (item.targetSets > FitnessPlan.MIN_TARGET) {
                    item.targetSets -= 1
                    row.targetValue.text = item.targetSets.toString()
                }
            }
            row.incTargetButton.setOnClickListener {
                if (item.targetSets < FitnessPlan.MAX_TARGET) {
                    item.targetSets += 1
                    row.targetValue.text = item.targetSets.toString()
                }
            }

            row.moveUpButton.isEnabled = index > 0
            row.moveUpButton.setOnClickListener {
                if (index > 0) {
                    val prev = draft[index - 1]
                    draft[index - 1] = draft[index]
                    draft[index] = prev
                    renderEditList()
                }
            }
            row.moveDownButton.isEnabled = index < draft.lastIndex
            row.moveDownButton.setOnClickListener {
                if (index < draft.lastIndex) {
                    val next = draft[index + 1]
                    draft[index + 1] = draft[index]
                    draft[index] = next
                    renderEditList()
                }
            }
            row.deleteItemButton.setOnClickListener {
                if (draft.size <= 1) {
                    activity.toast(activity.getString(R.string.fitness_min_one_toast))
                } else {
                    draft.removeAt(index)
                    renderEditList()
                }
            }
        }
    }

    private fun onTapItem(item: FitnessItem) {
        val (next, event) = FitnessPlan.increment(state, item.id, FitnessPlan.todayKey())
        state = next
        app.settings.saveFitnessState(state)
        app.session.bumpData()
        render()
        when (event) {
            FitnessEvent.DAY_COMPLETED ->
                activity.toast(activity.getString(R.string.fitness_day_completed_toast))
            FitnessEvent.ALREADY_FULL ->
                activity.toast(activity.getString(R.string.fitness_already_full_toast, item.name, item.targetSets))
            else -> Unit
        }
    }

    private fun onLongPressItem(item: FitnessItem) {
        val (next, event) = FitnessPlan.decrement(state, item.id, FitnessPlan.todayKey())
        state = next
        app.settings.saveFitnessState(state)
        app.session.bumpData()
        render()
        when (event) {
            FitnessEvent.DAY_REVERTED ->
                activity.toast(activity.getString(R.string.fitness_day_reverted_toast))
            FitnessEvent.DECREMENTED ->
                activity.toast(
                    activity.getString(
                        R.string.fitness_reverted_set_toast,
                        item.name,
                        state.doneFor(item),
                        item.targetSets,
                    ),
                )
            FitnessEvent.ALREADY_ZERO ->
                activity.toast(activity.getString(R.string.fitness_already_zero_toast, item.name))
            else -> Unit
        }
    }

    private fun saveEdit() {
        val converted = draft.map { FitnessItem(it.id, it.name, it.targetSets) }
        val updated = FitnessPlan.updateItems(state, converted, FitnessPlan.todayKey())
        if (updated == null) {
            activity.toast(activity.getString(R.string.fitness_empty_save_toast))
            return
        }
        state = updated
        editing = false
        app.settings.saveFitnessState(state)
        app.session.bumpData()
        render()
        activity.toast(activity.getString(R.string.fitness_saved_plan_toast, state.totalItems))
    }
}
