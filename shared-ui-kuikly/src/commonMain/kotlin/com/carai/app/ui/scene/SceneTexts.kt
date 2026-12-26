package com.carai.app.ui.scene

import com.carai.app.core.i18n.text

internal object SceneTexts {
    val sceneDeleted by text(zh = "这个场景已经删除了", en = "This scene has been deleted")
    val newScene by text(zh = "新建场景", en = "New scene")
    val editScene by text(zh = "修改场景", en = "Edit scene")
    val addAction by text(zh = "添加操作", en = "Add action")
    fun confirmDelete(name: String) = text(zh = "删除「$name」？", en = "Delete “$name”?").value
    val deleteSceneHint by text(zh = "删除后不再自动执行", en = "It will no longer run automatically")
    val sceneNameHint by text(zh = "如「上班出发」", en = "e.g. Leave for work")
    val runsInOrder by text(zh = "按顺序执行", en = "Runs in order")
    val shortcutHint by text(zh = "从桌面打开后，确认一下就会执行。", en = "Opening it from the home screen asks you to confirm, then runs it.")
    val addToHomeScreen by text(zh = "添加到桌面", en = "Add to home screen")
    val deleteScene by text(zh = "删除场景", en = "Delete scene")
    val runAt by text(zh = "执行时间", en = "Run at")
    fun deleteAction(action: String) = text(zh = "删除$action", en = "Delete: $action").value
    val schedule by text(zh = "定时", en = "Schedule")
    fun nextRun(time: String) = text(zh = "下次执行：$time。由车辆自动执行，手机不用开着。", en = "Next run: $time. The vehicle runs it by itself, so your phone can be off.").value
    val runAutomatically by text(zh = "自动执行", en = "Run automatically")
    val autoRunHint by text(zh = "适合出发前提前备车", en = "Handy for getting the car ready before you leave")
    val time by text(zh = "时间", en = "Time")
    val chooseDays by text(zh = "选择哪几天执行", en = "Choose days")
    val sceneBusy by text(zh = "请等当前场景执行完", en = "Please wait for the current scene to finish")
    fun confirmRun(name: String) = text(zh = "执行「$name」？", en = "Run “$name”?").value
    val run by text(zh = "执行", en = "Run")
    fun verifyToRun(name: String) = text(zh = "验证身份以执行「$name」", en = "Verify your identity to run “$name”").value
    fun sceneDone(name: String) = text(zh = "「$name」已执行", en = "“$name” finished").value
    fun stepsFailed(count: Int) = text(zh = "有 $count 步没有成功", en = "Steps that failed: $count").value
    fun stepFailure(action: String, reason: String) = text(zh = "$action：$reason", en = "$action: $reason").value
    val noScenes by text(zh = "还没有自己的场景。可以从下面的推荐里加一个，也可以新建。", en = "No scenes yet. Add a suggestion below or create your own.")
    val suggested by text(zh = "推荐场景", en = "Suggested")
    val add by text(zh = "添加", en = "Add")
    val runManually by text(zh = "手动执行", en = "Run manually")
    fun runsAt(days: String, time: String) = text(zh = "$days $time 自动执行", en = "Runs $days at $time").value
    val scheduleOff by text(zh = "定时已关闭", en = "Schedule off")
    val noResponse by text(zh = "车辆没有执行", en = "the vehicle didn't respond")
}
