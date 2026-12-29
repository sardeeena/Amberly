package com.example

import com.example.data.QuestionType
import com.example.data.SurveyQuestion
import com.example.data.local.SurveyDraftCodec
import com.example.domain.SurveyDraftAnswers
import com.example.domain.SurveyValidationResult
import com.example.domain.SurveyValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SurveyValidatorTest {

    private val questions = listOf(
        SurveyQuestion("q1", "Pick one", type = QuestionType.SINGLE_CHOICE, options = listOf("A", "B"), required = true),
        SurveyQuestion("q2", "Pick any", type = QuestionType.MULTI_CHOICE, options = listOf("X", "Y"), required = true),
        SurveyQuestion("q3", "Rate 1-5", type = QuestionType.RATING_SCALE, required = true),
        SurveyQuestion("q4", "Comments", type = QuestionType.SHORT_TEXT, required = false),
    )

    @Test
    fun `validates required questions and optional text length`() {
        val empty = SurveyDraftAnswers()
        assertTrue(SurveyValidator.validateQuestion(questions[0], empty) is SurveyValidationResult.MissingAnswer)
        assertTrue(SurveyValidator.validateQuestion(questions[1], empty) is SurveyValidationResult.MissingAnswer)
        assertTrue(SurveyValidator.validateQuestion(questions[2], empty) is SurveyValidationResult.MissingAnswer)
        assertTrue(SurveyValidator.validateQuestion(questions[3], empty) is SurveyValidationResult.Valid)

        val tooLong = SurveyDraftAnswers(textAnswers = mapOf("q4" to "a".repeat(501)))
        assertTrue(SurveyValidator.validateQuestion(questions[3], tooLong) is SurveyValidationResult.MissingAnswer)

        val outOfRangeRating = SurveyDraftAnswers(ratingAnswers = mapOf("q3" to 7))
        assertTrue(SurveyValidator.validateQuestion(questions[2], outOfRangeRating) is SurveyValidationResult.MissingAnswer)

        val complete = SurveyDraftAnswers(
            singleAnswers = mapOf("q1" to "A"),
            multiAnswers = mapOf("q2" to setOf("X", "Y")),
            ratingAnswers = mapOf("q3" to 5),
            textAnswers = mapOf("q4" to "Great experience"),
        )
        assertTrue(SurveyValidator.validateAll(questions, complete) is SurveyValidationResult.Valid)
    }

    @Test
    fun `survey draft codec round trips all answer types cleanly`() {
        val original = SurveyDraftAnswers(
            singleAnswers = mapOf("q1" to "Almost every weekday"),
            multiAnswers = mapOf("q2" to setOf("Fast pickup", "Eco-friendly packaging")),
            ratingAnswers = mapOf("q3" to 4),
            textAnswers = mapOf("q4" to "Keep lids secure"),
        )
        val encoded = SurveyDraftCodec.encode(original)
        val decoded = SurveyDraftCodec.decode(encoded)
        assertEquals(original, decoded)
    }
}
