package com.onfilm.apodbackend.service;

import com.onfilm.apodbackend.dto.ApodResponse;
import com.onfilm.apodbackend.model.Apod;
import com.onfilm.apodbackend.repository.ApodRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the {@link ApodServiceImpl} class.
 */
@ExtendWith(MockitoExtension.class)
class ApodServiceImplTest {

    @Mock
    private NasaClient nasaClient;

    @Mock
    private ApodRepository apodRepository;

    @InjectMocks
    private ApodServiceImpl apodService;

    /**
     * Tests that {@code getApod} returns the cached local DB record without calling NASA API.
     */
    @Test
    void getApod_WhenPresentInDatabase_ShouldReturnWithoutCallingNasaClient() {
        LocalDate date = LocalDate.of(2023, 10, 1);
        Apod apod = new Apod();
        apod.setDate(date);
        apod.setTitle("Local Title");

        when(apodRepository.findById(date)).thenReturn(Optional.of(apod));

        Mono<ApodResponse> result = apodService.getApod(date);

        StepVerifier.create(result)
                .expectNextMatches(response -> "Local Title".equals(response.getTitle()) && date.equals(response.getDate()))
                .verifyComplete();

        verify(nasaClient, never()).fetchApod(any());
    }

    /**
     * Tests that {@code getApod} falls back to {@code NasaClient} when missing from DB.
     */
    @Test
    void getApod_WhenMissingInDatabase_ShouldCallNasaClient() {
        LocalDate date = LocalDate.of(2023, 10, 1);
        ApodResponse mockResponse = new ApodResponse();
        mockResponse.setTitle("Test Title");

        when(apodRepository.findById(date)).thenReturn(Optional.empty());
        when(nasaClient.fetchApod(date)).thenReturn(Mono.just(mockResponse));

        Mono<ApodResponse> result = apodService.getApod(date);

        StepVerifier.create(result)
                .expectNextMatches(response -> "Test Title".equals(response.getTitle()))
                .verifyComplete();

        verify(nasaClient).fetchApod(date);
    }

    /**
     * Tests that {@code getApod} propagates errors from {@code NasaClient}.
     */
    @Test
    void getApod_NasaClientThrowsError_ShouldReturnError() {
        LocalDate date = LocalDate.of(2023, 10, 1);
        RuntimeException expectedError = new RuntimeException("NasaClient error");

        when(apodRepository.findById(date)).thenReturn(Optional.empty());
        when(nasaClient.fetchApod(date)).thenReturn(Mono.error(expectedError));

        Mono<ApodResponse> result = apodService.getApod(date);

        StepVerifier.create(result)
                .expectErrorMatches(t -> t instanceof RuntimeException && "NasaClient error".equals(t.getMessage()))
                .verify();

        verify(nasaClient).fetchApod(date);
    }

    /**
     * Tests that {@code getApods} uses default pagination and unsorted query when params are null.
     */
    @Test
    void getApods_NoParams_ShouldUseDefaultPageable() {
        Apod apod1 = new Apod();
        apod1.setDate(LocalDate.of(2023, 1, 1));
        apod1.setTitle("Apod 1");
        Apod apod2 = new Apod();
        apod2.setDate(LocalDate.of(2023, 1, 2));
        apod2.setTitle("Apod 2");
        Pageable expected = PageRequest.of(0, 20, Sort.unsorted());

        when(apodRepository.findAll(expected)).thenReturn(new PageImpl<>(Arrays.asList(apod1, apod2)));

        Flux<ApodResponse> result = apodService.getApods(null, null, null, null);

        StepVerifier.create(result)
                .expectNextMatches(response -> "Apod 1".equals(response.getTitle()))
                .expectNextMatches(response -> "Apod 2".equals(response.getTitle()))
                .verifyComplete();

        verify(apodRepository).findAll(expected);
    }

    /**
     * Tests that {@code getApods} treats empty sort field as unsorted and non-positive size as default.
     */
    @Test
    void getApods_EmptySortAndInvalidOffsetSize_ShouldFallbackToDefaults() {
        Pageable expected = PageRequest.of(0, 20, Sort.unsorted());
        when(apodRepository.findAll(expected)).thenReturn(new PageImpl<>(Collections.emptyList()));

        Flux<ApodResponse> result = apodService.getApods("", "asc", -5, 0);

        StepVerifier.create(result)
                .expectNextCount(0)
                .verifyComplete();

        verify(apodRepository).findAll(expected);
    }

    /**
     * Tests that {@code getApods} applies descending sort, offset, and size using {@link PageRequest}.
     */
    @Test
    void getApods_WithSortDescOffsetAndSize_ShouldPaginateAtDatabaseLevel() {
        Apod apod = new Apod();
        apod.setDate(LocalDate.of(2023, 1, 2));
        apod.setTitle("Apod 2");
        Pageable expected = PageRequest.of(1, 6, Sort.by(Sort.Direction.DESC, "date"));

        when(apodRepository.findAll(expected)).thenReturn(new PageImpl<>(List.of(apod)));

        Flux<ApodResponse> result = apodService.getApods("date", "desc", 6, 6);

        StepVerifier.create(result)
                .expectNextMatches(response -> "Apod 2".equals(response.getTitle()))
                .verifyComplete();

        verify(apodRepository).findAll(expected);
    }

    /**
     * Tests that {@code getApods} defaults sort order to ASC when sortOrder is null.
     */
    @Test
    void getApods_WithSortFieldAndNullOrder_ShouldSortAscending() {
        Pageable expected = PageRequest.of(0, 6, Sort.by(Sort.Direction.ASC, "date"));
        when(apodRepository.findAll(expected)).thenReturn(new PageImpl<>(Collections.emptyList()));

        Flux<ApodResponse> result = apodService.getApods("date", null, 0, 6);

        StepVerifier.create(result)
                .expectNextCount(0)
                .verifyComplete();

        verify(apodRepository).findAll(expected);
    }

    /**
     * Tests that {@code searchApods} returns matching APODs using DB-level pagination.
     */
    @Test
    void searchApods_ShouldReturnMatchingApods() {
        String searchTerm = "galaxy";
        Pageable pageable = PageRequest.of(0, 20, Sort.unsorted());
        Apod apod1 = new Apod();
        apod1.setTitle("Andromeda Galaxy");
        Apod apod2 = new Apod();
        apod2.setTitle("Pinwheel Galaxy");

        when(apodRepository.findByTitleContainingIgnoreCaseOrExplanationContainingIgnoreCase(
                eq(searchTerm), eq(searchTerm), eq(pageable)))
                .thenReturn(Arrays.asList(apod1, apod2));

        Flux<ApodResponse> result = apodService.searchApods(searchTerm, null, null, null, 20);

        StepVerifier.create(result)
                .expectNextMatches(response -> "Andromeda Galaxy".equals(response.getTitle()))
                .expectNextMatches(response -> "Pinwheel Galaxy".equals(response.getTitle()))
                .verifyComplete();

        verify(apodRepository).findByTitleContainingIgnoreCaseOrExplanationContainingIgnoreCase(
                eq(searchTerm), eq(searchTerm), eq(pageable));
    }

    /**
     * Tests that {@code searchApods} handles sort, offset, and size correctly.
     */
    @Test
    void searchApods_WithAllParams_ShouldReturnSortedAndPaginatedApods() {
        String searchTerm = "planet";
        Pageable pageable = PageRequest.of(1, 1, Sort.by(Sort.Direction.DESC, "date"));
        Apod apod = new Apod();
        apod.setDate(LocalDate.of(2023, 1, 1));
        apod.setTitle("Mars Planet");

        when(apodRepository.findByTitleContainingIgnoreCaseOrExplanationContainingIgnoreCase(
                eq(searchTerm), eq(searchTerm), eq(pageable)))
                .thenReturn(List.of(apod));

        Flux<ApodResponse> result = apodService.searchApods(searchTerm, "date", "desc", 1, 1);

        StepVerifier.create(result)
                .expectNextMatches(response -> "Mars Planet".equals(response.getTitle()))
                .verifyComplete();

        verify(apodRepository).findByTitleContainingIgnoreCaseOrExplanationContainingIgnoreCase(
                eq(searchTerm), eq(searchTerm), eq(pageable));
    }
}
