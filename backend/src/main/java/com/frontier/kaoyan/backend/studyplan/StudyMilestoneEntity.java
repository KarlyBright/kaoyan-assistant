package com.frontier.kaoyan.backend.studyplan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "study_milestone")
public class StudyMilestoneEntity {

    @Id
    @Column(nullable = false, length = 64)
    private String id;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(nullable = false, length = 32)
    private String deadline;

    @Column(nullable = false)
    private int progress;

    @Column(name = "subtask_total", nullable = false)
    private int subtaskTotal;

    @Column(name = "subtask_done", nullable = false)
    private int subtaskDone;

    @Column(name = "source_type", nullable = false, length = 32)
    private String sourceType;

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

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getDeadline() {
        return deadline;
    }

    public void setDeadline(String deadline) {
        this.deadline = deadline;
    }

    public int getProgress() {
        return progress;
    }

    public void setProgress(int progress) {
        this.progress = progress;
    }

    public int getSubtaskTotal() {
        return subtaskTotal;
    }

    public void setSubtaskTotal(int subtaskTotal) {
        this.subtaskTotal = subtaskTotal;
    }

    public int getSubtaskDone() {
        return subtaskDone;
    }

    public void setSubtaskDone(int subtaskDone) {
        this.subtaskDone = subtaskDone;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public String getSourceType() {
        return sourceType;
    }

    public void setSourceType(String sourceType) {
        this.sourceType = sourceType;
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
