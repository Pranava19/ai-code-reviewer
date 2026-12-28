package com.pranav.aicodereviewer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PrReviewRepository extends JpaRepository<PrReview, Long> {

    Optional<PrReview> findByRepoFullNameAndPrNumberAndHeadSha(String repoFullName, int prNumber, String headSha);

    List<PrReview> findByRepoFullNameOrderByCreatedAtDesc(String repoFullName);

    List<PrReview> findByRepoFullNameAndPrNumberOrderByCreatedAtDesc(String repoFullName, int prNumber);
}
