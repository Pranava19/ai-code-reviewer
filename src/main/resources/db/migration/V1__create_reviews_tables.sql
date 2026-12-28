CREATE TABLE pr_reviews (
    id BIGSERIAL PRIMARY KEY,
    repo_full_name VARCHAR(255) NOT NULL,
    pr_number INT NOT NULL,
    head_sha VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    summary TEXT,
    error_message TEXT,
    comment_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_pr_reviews_repo_pr_sha UNIQUE (repo_full_name, pr_number, head_sha)
);

CREATE TABLE pr_review_comments (
    id BIGSERIAL PRIMARY KEY,
    review_id BIGINT NOT NULL REFERENCES pr_reviews(id) ON DELETE CASCADE,
    path VARCHAR(512) NOT NULL,
    line_number INT NOT NULL,
    severity VARCHAR(16) NOT NULL,
    body TEXT NOT NULL
);
