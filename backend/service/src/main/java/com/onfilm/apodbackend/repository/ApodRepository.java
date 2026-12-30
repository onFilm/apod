package com.onfilm.apodbackend.repository;

import com.onfilm.apodbackend.model.Apod;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

/**
 * Repository interface for managing {@link Apod} entities.
 */
@Repository
public interface ApodRepository extends JpaRepository<Apod, LocalDate> {

    /**
     * Fallback substring search (useful for H2 tests and simple queries).
     *
     * @param title       Title substring.
     * @param explanation Explanation substring.
     * @param pageable    Pagination and sort info.
     * @return Matching APOD records.
     */
    List<Apod> findByTitleContainingIgnoreCaseOrExplanationContainingIgnoreCase(
            String title, String explanation, Pageable pageable);

    /**
     * PostgreSQL full-text search using the generated {@code search_vector} column and GIN index.
     *
     * @param query    Natural/multi-word search query (e.g. {@code "Uranus rings"}).
     * @param pageable Pagination and sort info.
     * @return Matching APOD records.
     */
    @Query(
            value = "SELECT * FROM apod WHERE search_vector @@ websearch_to_tsquery('english', :query)",
            countQuery = "SELECT count(*) FROM apod WHERE search_vector @@ websearch_to_tsquery('english', :query)",
            nativeQuery = true
    )
    List<Apod> searchFullText(@Param("query") String query, Pageable pageable);
}
