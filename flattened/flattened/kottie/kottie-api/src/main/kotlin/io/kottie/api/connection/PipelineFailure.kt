package io.kottie.api.connection

import java.util.UUID

enum class PipelineFailureAction {
    CONTINUE,
    CANCEL,
    DISCONNECT
}

data class PipelineFailure(
    val handlerName: String,
    val connectionId: UUID?,
    val stage: PipelineStage?,
    val cause: Throwable
)

fun interface PipelineExceptionHandler {
    fun handle(failure: PipelineFailure): PipelineFailureAction
}

enum class PipelineOutcomeKind {
    SUCCESS,
    CANCELLED,
    FAILED,
    DISCONNECTED
}

data class PipelineOutcome(
    val kind: PipelineOutcomeKind,
    val failure: PipelineFailure? = null,
    val cancelled: Boolean = false
)
