package com.guesssong.web.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import com.guesssong.score.HighScore;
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
            int lyricCount,
            boolean namedAfterArtist,
            Map<String, HighScore> bestByMode) {
    }

    /**
     * 新请求使用 gameplay + difficulty。mode 只为兼容旧页面/旧请求保留；
     * 只有在前两者都为空时才按旧 mode 别名解析。
     */
    public record StartGameRequest(
            @NotBlank(message = "请选择板块") String boardId,
            @Min(value = 1, message = "题数至少为 1") int count,
            String gameplay,
            String difficulty,
            String mode) {
    }

    /**
     * 歌词玩法额外带出题唱段：hintLines 是已唱出的提示句，
     * playStartSeconds/pauseAtSeconds 是播放区间（秒），等于 0 表示普通玩法。
     * 简易猜歌名玩法额外带出已打乱的四个 options（包含正确答案）。
     */
    public record QuestionView(
            int index,
            String audioUrl,
            List<String> hintLines,
            double playStartSeconds,
            double pauseAtSeconds,
            List<String> options) {
    }

    public record StartGameResponse(
            String gameId,
            String boardId,
            String boardName,
            String gameplay,
            String difficulty,
            String modeCode,
            String answerKind,
            int limitSeconds,
            int questionCount,
            List<String> choices,
            List<QuestionView> questions) {
    }

    public record AnswerRequest(
            @Min(value = 0, message = "题号不合法") int index,
            @Size(max = 200, message = "答案太长了") String answer,
            @Min(value = 0, message = "用时不能为负数") long elapsedMs) {
    }

    public record AnswerResponse(
            int index,
            boolean correct,
            BigDecimal score,
            long elapsedMs,
            String title,
            String artist,
            String eraCode,
            String eraLabel,
            String correctAnswer,
            String answerKind) {
    }

    public record SkipRequest(
            @Min(value = 0, message = "题号不合法") int index) {
    }

    public record SkipResponse(
            int index,
            boolean skipped,
            BigDecimal score,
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
            BigDecimal score,
            String correctAnswer,
            String answerKind) {
    }

    public record FinishResponse(
            String boardId,
            String boardName,
            String gameplay,
            String difficulty,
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
