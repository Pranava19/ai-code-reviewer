package com.pranav.aicodereviewer;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Persisted record of a pull request AI code review.
 */
@Entity
@Table(
        name = "pr_reviews",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_pr_reviews_repo_pr_sha",
                columnNames = {"repo_full_name", "pr_number", "head_sha"}
        )
)
@Getter
@Setter
@NoArgsConstructor
public class PrReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "repo_full_name", nullable = false, length = 255)
    private String repoFullName;

    @Column(name = "pr_number", nullable = false)
    private int prNumber;

    @Column(name = "head_sha", nullable = false, length = 64)
    private String headSha;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ReviewStatus status;

    @Column(name = "summary", columnDefinition = "TEXT")
    private String summary;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "comment_count", nullable = false)
    private int commentCount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "review", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<PrReviewComment> comments = new ArrayList<>();

    public PrReview(String repoFullName, int prNumber, String headSha, ReviewStatus status) {
        this.repoFullName = repoFullName;
        this.prNumber = prNumber;
        this.headSha = headSha;
        this.status = status;
    }

    public void addComment(PrReviewComment comment) {
        comment.setReview(this);
        this.comments.add(comment);
    }

    public void clearComments() {
        for (PrReviewComment comment : this.comments) {
            comment.setReview(null);
        }
        this.comments.clear();
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        if (this.updatedAt == null) {
            this.updatedAt = now;
        }
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }
}
