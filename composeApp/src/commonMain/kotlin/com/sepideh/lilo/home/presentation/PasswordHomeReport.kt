package com.sepideh.lilo.home.presentation

import com.sepideh.lilo.home.presentation.model.PasswordReportDetail
import com.sepideh.lilo.password.domain.model.Password

internal fun passwordHomeReport(records: List<Password>, totalCount: Int): PasswordReportDetail {
    val latest = records.maxWithOrNull(compareBy<Password> { it.createdAt }.thenBy { it.id })
    return PasswordReportDetail(totalCount, latest?.serviceName.orEmpty(),
        latest?.username?.takeIf { it.isNotBlank() } ?: latest?.title.orEmpty(), totalCount,
        latest?.serviceId, latest?.createdAt, latest?.serviceNameFa.orEmpty(), latest?.id?.takeIf { it.isNotBlank() })
}
