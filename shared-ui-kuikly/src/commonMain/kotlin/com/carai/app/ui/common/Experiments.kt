package com.carai.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import com.carai.app.core.config.Assignment
import com.carai.app.core.config.Experiment
import com.carai.app.domain.AppGraph

/** 现在该显示哪个方案；配置、账号变了，或到了开始、结束时间会自己更新。看到之后把它原样传给 `graph.experiments.exposed` */
@Composable
internal fun rememberExperiment(graph: AppGraph, experiment: Experiment): State<Assignment> =
    remember(experiment) { graph.experiments.flow(experiment) }.collectAsState(remember(experiment) { graph.experiments.current(experiment) })
