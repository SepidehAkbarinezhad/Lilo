package com.sepideh.lilo.home.presentation

import com.sepideh.lilo.app.navigation.AppRoutes
import com.sepideh.lilo.core.presentation.BaseAction
import com.sepideh.lilo.home.presentation.model.LiloFeature

sealed interface HomeAction : BaseAction {
    data class OpenFeature(val destination: AppRoutes) : HomeAction
    data object AcknowledgePasswordNotice : HomeAction
    data class CompleteTask(val id: Long) : HomeAction
    data class RetryFeature(val feature: LiloFeature) : HomeAction
    data class ObserveFeature(val feature: LiloFeature) : HomeAction

}
