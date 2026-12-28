package com.carai.app.domain.vehicle.livery

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 涂装编辑的状态。[panel] 是正在编辑的面，[layerId] 是选中的图片 */
data class LiveryEditState(val design: LiveryDesign, val panel: String, val layerId: Int? = null, val canUndo: Boolean = false) {
    val layer: LiveryLayer? get() = design.layers.firstOrNull { it.id == layerId }
}

/** 涂装编辑：选面、加图、调整、撤销。只管数据，画面由 3D 视图按 [LiveryDesign.toTexture] 更新 */
class LiveryEditor(color: String, panel: String) {
    private val _state = MutableStateFlow(LiveryEditState(LiveryDesign(color), panel))
    val state: StateFlow<LiveryEditState> = _state.asStateFlow()
    private val history = ArrayDeque<LiveryDesign>()
    private var committed = _state.value.design

    /** 换一个面，顺便选中这个面上最上层的图片 */
    fun select(panel: String) = _state.update { s -> s.copy(panel = panel, layerId = s.design.layers.lastOrNull { it.panel == panel }?.id) }

    fun paint(color: String) = change { it.copy(design = it.design.copy(color = color)) }

    /** 在 [panel] 上加一张图并选中它；已经满了返回 false */
    fun add(image: String, panel: String = _state.value.panel, scale: Float = 1f): Boolean {
        if (_state.value.design.isFull) return false
        change { s ->
            val design = s.design.add(panel, image, scale)
            s.copy(design = design, panel = panel, layerId = design.layers.last().id)
        }
        return true
    }

    /** 调整选中的图片。滑块拖动时会连续调用，松手后调一次 [commit]，撤销才会一步退回拖动之前 */
    fun edit(change: (LiveryLayer) -> LiveryLayer) = _state.update { s -> s.layerId?.let { s.copy(design = s.design.edit(it, change)) } ?: s }

    fun commit() {
        val design = _state.value.design
        if (design == committed) return
        if (history.size == MAX_HISTORY) history.removeFirst()
        history.addLast(committed)
        committed = design
        _state.update { it.copy(canUndo = true) }
    }

    fun remove() {
        val id = _state.value.layerId ?: return
        change { it.copy(design = it.design.remove(id)) }
        select(_state.value.panel)
    }

    fun undo() {
        committed = history.removeLastOrNull() ?: return
        _state.update { it.copy(design = committed, canUndo = history.isNotEmpty()) }
        // 选中的图片可能已经被撤销掉了
        if (_state.value.layer == null) select(_state.value.panel)
    }

    private fun change(block: (LiveryEditState) -> LiveryEditState) {
        _state.update(block)
        commit()
    }

    private companion object {
        const val MAX_HISTORY = 30
    }
}
