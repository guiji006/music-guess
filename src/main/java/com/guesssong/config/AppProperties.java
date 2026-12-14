package com.guesssong.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    /** 题库目录，默认相对项目根目录的 music/ */
    private String musicDir = "music";

    /** 数据目录（最高分 JSON），默认相对项目根目录的 data/ */
    private String dataDir = "data";

    /** 急速抢答模式只播放前多少秒 */
    private int previewSeconds = 10;

    /** 对局多久没结束就回收 */
    private int sessionTtlMinutes = 120;

    public String getMusicDir() {
        return musicDir;
    }

    public void setMusicDir(String musicDir) {
        this.musicDir = musicDir;
    }

    public String getDataDir() {
        return dataDir;
    }

    public void setDataDir(String dataDir) {
        this.dataDir = dataDir;
    }

    public int getPreviewSeconds() {
        return previewSeconds;
    }

    public void setPreviewSeconds(int previewSeconds) {
        this.previewSeconds = previewSeconds;
    }

    public int getSessionTtlMinutes() {
        return sessionTtlMinutes;
    }

    public void setSessionTtlMinutes(int sessionTtlMinutes) {
        this.sessionTtlMinutes = sessionTtlMinutes;
    }
}
