package com.pranav.aicodereviewer;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Persisted inline comment belonging to a {@link PrReview}.
 */
@Entity
@Table(name = "pr_review_comments")
@Getter
@Setter
@NoArgsConstructor
public class PrReviewComment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "review_id", nullable = false)
    private PrReview review;

    @Column(name = "path", nullable = false, length = 512)
    private String path;

    @Column(name = "line_number", nullable = false)
    private int lineNumber;

    @Column(name = "severity", nullable = false, length = 16)
    private String severity;

    @Column(name = "body", nullable = false, columnDefinition = "TEXT")
    private String body;

    public PrReviewComment(String path, int lineNumber, String severity, String body) {
        this.path = path;
        this.lineNumber = lineNumber;
        this.severity = severity;
        this.body = body;
    }
}
