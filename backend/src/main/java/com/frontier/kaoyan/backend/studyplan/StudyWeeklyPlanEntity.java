package com.frontier.kaoyan.backend.studyplan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "study_weekly_plan")
public class StudyWeeklyPlanEntity {

    @Id
    @Column(nullable = false, length = 64)
    private String id;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @Column(name = "plan_id", length = 64)
    private String planId;

    @Column(name = "phase_id", length = 64)
    private String phaseId;

    @Column(name = "week_index", nullable = false)
    private int weekIndex;

    @Column(name = "week_label", nullable = false, length = 64)
    private String weekLabel;

    @Column(name = "start_date", nullable = false, length = 32)
    private String startDate;

    @Column(name = "end_date", nullable = false, length = 32)
    private String endDate;

    @Column(nullable = false, length = 255)
    private String goal;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String focus;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String summary;

    @Column(name = "focus_subjects_text", nullable = false, columnDefinition = "TEXT")
    private String focusSubjectsText;

    @Column(name = "subject_distribution_text", nullable = false, columnDefinition = "TEXT")
    private String subjectDistributionText;

    @Column(nullable = false)
    private int progress;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(name = "created_at", nullable = false)
    private long createdAt;

    @Column(name = "updated_at", nullable = false)
    private long updatedAt;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getWeekLabel() {
        return weekLabel;
    }

    public String getPlanId() {
        return planId;
    }

    public void setPlanId(String planId) {
        this.planId = planId;
    }

    public String getPhaseId() {
        return phaseId;
    }

    public void setPhaseId(String phaseId) {
        this.phaseId = phaseId;
    }

    public int getWeekIndex() {
        return weekIndex;
    }

    public void setWeekIndex(int weekIndex) {
        this.weekIndex = weekIndex;
    }

    public void setWeekLabel(String weekLabel) {
        this.weekLabel = weekLabel;
    }

    public String getStartDate() {
        return startDate;
    }

    public void setStartDate(String startDate) {
        this.startDate = startDate;
    }

    public String getEndDate() {
        return endDate;
    }

    public void setEndDate(String endDate) {
        this.endDate = endDate;
    }

    public String getGoal() {
        return goal;
    }

    public void setGoal(String goal) {
        this.goal = goal;
    }

    public String getFocus() {
        return focus;
    }

    public void setFocus(String focus) {
        this.focus = focus;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public String getFocusSubjectsText() {
        return focusSubjectsText;
    }

    public void setFocusSubjectsText(String focusSubjectsText) {
        this.focusSubjectsText = focusSubjectsText;
    }

    public String getSubjectDistributionText() {
        return subjectDistributionText;
    }

    public void setSubjectDistributionText(String subjectDistributionText) {
        this.subjectDistributionText = subjectDistributionText;
    }

    public int getProgress() {
        return progress;
    }

    public void setProgress(int progress) {
        this.progress = progress;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }
}
