package com.frontier.kaoyan.backend.studyplan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "study_plan_profile")
public class StudyPlanProfileEntity {

    @Id
    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @Column(name = "target_school", nullable = false, length = 255)
    private String targetSchool;

    @Column(name = "target_major", nullable = false, length = 255)
    private String targetMajor;

    @Column(name = "exam_subjects_text", nullable = false, columnDefinition = "TEXT")
    private String examSubjectsText;

    @Column(name = "daily_hours", nullable = false)
    private int dailyHours;

    @Column(name = "current_progress", nullable = false, columnDefinition = "TEXT")
    private String currentProgress;

    @Column(name = "exam_date", nullable = false, length = 32)
    private String examDate;

    @Column(name = "confirmed_at", nullable = false)
    private long confirmedAt;

    @Column(name = "updated_at", nullable = false)
    private long updatedAt;

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getTargetSchool() {
        return targetSchool;
    }

    public void setTargetSchool(String targetSchool) {
        this.targetSchool = targetSchool;
    }

    public String getTargetMajor() {
        return targetMajor;
    }

    public void setTargetMajor(String targetMajor) {
        this.targetMajor = targetMajor;
    }

    public String getExamSubjectsText() {
        return examSubjectsText;
    }

    public void setExamSubjectsText(String examSubjectsText) {
        this.examSubjectsText = examSubjectsText;
    }

    public int getDailyHours() {
        return dailyHours;
    }

    public void setDailyHours(int dailyHours) {
        this.dailyHours = dailyHours;
    }

    public String getCurrentProgress() {
        return currentProgress;
    }

    public void setCurrentProgress(String currentProgress) {
        this.currentProgress = currentProgress;
    }

    public String getExamDate() {
        return examDate;
    }

    public void setExamDate(String examDate) {
        this.examDate = examDate;
    }

    public long getConfirmedAt() {
        return confirmedAt;
    }

    public void setConfirmedAt(long confirmedAt) {
        this.confirmedAt = confirmedAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }
}
