package com.guesssong.web.dto;

import java.util.List;
import java.util.Map;

import com.guesssong.score.HighScore;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 接口出入参。统一放这里，方便对照前端 js/api.js。
 */
public final class ApiDtos {

    private ApiDtos() {
    }

    public record BoardView(
            String id,
            String name,
            int count,
            int singerCount,
            int eraCount,
            Map<String, HighScore> bestByMode) {
    }

    public record StartGameRequest(
            @NotBlank(message = "请选择板块") String boardId,
            @Min(value = 1, message = "题数至少为 1") int count,
            String mode) {
    }

    public record QuestionView(int index, String audioUrl) {
    }

    public record StartGameResponse(
            String gameId,
            String boardId,
            String boardName,
            String mode,
            String answerKind,
            int limitSeconds,
            int questionCount,
            List<String> choices,
            List<QuestionView> questions) {
    }

    public record AnswerRequest(
            @Min(value = 0, message = "题号不合法") int index,
            @Size(max = 200, message = "答案太长了") String answer,
            @Min(value = 0, message = "用时不能为负数") long elapsedMs,
            boolean usedContinue,
            @Min(value = 0, message = "继续听次数不能为负数")
            @Max(value = 99, message = "继续听次数不合法")
            int continueCount) {
    }

    public record AnswerResponse(
            int index,
            boolean correct,
            int score,
            long elapsedMs,
            String title,
            String artist,
            String eraCode,
            String eraLabel,
            String correctAnswer,
            String answerKind,
            boolean usedContinue,
            int continueCount,
            int deduction) {
    }

    public record SkipRequest(
            @Min(value = 0, message = "题号不合法") int index) {
    }

    public record SkipResponse(
            int index,
            boolean skipped,
            int score,
            long elapsedMs,
            String title,
            String artist,
            String eraCode,
            String eraLabel,
            String correctAnswer,
            String answerKind) {
    }

    public record ResultItemView(
            int index,
            String title,
            String artist,
            String eraCode,
            String eraLabel,
            boolean correct,
            boolean skipped,
            long elapsedMs,
            int score,
            boolean usedContinue,
            int continueCount,
            int deduction,
            String correctAnswer,
            String answerKind) {
    }

    public record FinishResponse(
            String boardId,
            String boardName,
            String mode,
            String answerKind,
            int questionCount,
            int total,
            int totalPossible,
            int correctCount,
            int skippedCount,
            List<ResultItemView> items,
            HighScore best,
            boolean newRecord) {
    }
}
