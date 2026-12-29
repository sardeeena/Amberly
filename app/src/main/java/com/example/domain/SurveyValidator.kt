package com.example.domain

import com.example.data.QuestionType
import com.example.data.SurveyQuestion

data class SurveyDraftAnswers(
    val singleAnswers: Map<String, String> = emptyMap(),
    val multiAnswers: Map<String, Set<String>> = emptyMap(),
    val ratingAnswers: Map<String, Int> = emptyMap(),
    val textAnswers: Map<String, String> = emptyMap(),
) {
    val hasAnyAnswer: Boolean
        get() = singleAnswers.isNotEmpty() ||
            multiAnswers.any { it.value.isNotEmpty() } ||
            ratingAnswers.isNotEmpty() ||
            textAnswers.any { it.value.isNotBlank() }
}

sealed interface SurveyValidationResult {
    data object Valid : SurveyValidationResult
    data class MissingAnswer(val questionId: String, val message: String) : SurveyValidationResult
}

object SurveyValidator {
    const val MAX_SHORT_TEXT_LENGTH = 500

    fun validateQuestion(
        question: SurveyQuestion,
        answers: SurveyDraftAnswers,
    ): SurveyValidationResult {
        return when (question.type) {
            QuestionType.SINGLE_CHOICE -> {
                if (question.required && answers.singleAnswers[question.id].isNullOrBlank()) {
                    SurveyValidationResult.MissingAnswer(question.id, "Please choose one option to continue.")
                } else {
                    SurveyValidationResult.Valid
                }
            }
            QuestionType.MULTI_CHOICE -> {
                if (question.required && answers.multiAnswers[question.id].isNullOrEmpty()) {
                    SurveyValidationResult.MissingAnswer(question.id, "Please select at least one option.")
                } else {
                    SurveyValidationResult.Valid
                }
            }
            QuestionType.RATING_SCALE -> {
                val rating = answers.ratingAnswers[question.id]
                if (question.required && (rating == null || rating !in 1..5)) {
                    SurveyValidationResult.MissingAnswer(question.id, "Please select a rating from 1 to 5.")
                } else {
                    SurveyValidationResult.Valid
                }
            }
            QuestionType.SHORT_TEXT -> {
                val text = answers.textAnswers[question.id].orEmpty()
                if (question.required && text.isBlank()) {
                    SurveyValidationResult.MissingAnswer(question.id, "Please enter a brief response.")
                } else if (text.length > MAX_SHORT_TEXT_LENGTH) {
                    SurveyValidationResult.MissingAnswer(
                        question.id,
                        "Please keep your response under $MAX_SHORT_TEXT_LENGTH characters."
                    )
                } else {
                    SurveyValidationResult.Valid
                }
            }
        }
    }

    fun validateAll(
        questions: List<SurveyQuestion>,
        answers: SurveyDraftAnswers,
    ): SurveyValidationResult {
        questions.forEach { q ->
            val result = validateQuestion(q, answers)
            if (result !is SurveyValidationResult.Valid) return result
        }
        return SurveyValidationResult.Valid
    }
}
