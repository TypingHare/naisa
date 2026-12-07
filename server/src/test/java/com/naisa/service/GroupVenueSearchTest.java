package com.naisa.service;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.BeanUtils;
import org.springframework.http.HttpStatus;

import com.naisa.exception.VenueException;
import com.naisa.model.common.EarthCoordinate;
import com.naisa.model.dto.SearchAlternativeVenuesRequest;
import com.naisa.model.dto.SearchAlternativeVenuesRequest.SearchConstraint;
import com.naisa.model.dto.SearchVenuesRequest;
import com.naisa.model.entity.OpeningInterval;
import com.naisa.model.entity.Venue;
import com.naisa.model.entity.VenueSport;
import com.naisa.model.vo.AlternativeVenueResponse;
import com.naisa.model.vo.VenueSearchResultResponse;
import com.naisa.repository.OpeningIntervalRepository;
import com.naisa.repository.ReviewRepository;
import com.naisa.repository.SportRepository;
import com.naisa.repository.VenueRepository;
import com.naisa.repository.VenueSportRepository;
import com.naisa.util.Beans;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests group venue searches with mocked repositories and a fixed New York time.
 *
 * @author Andrew Hsu, Codex, James Chen, Codex
 */
@ExtendWith(MockitoExtension.class)
class GroupVenueSearchTest {
    private static final Long SPORT_ID = 3L;
    private static final ZoneId SEARCH_ZONE = ZoneId.of("America/New_York");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 19, 12, 0);

    @Mock
    private VenueRepository venueRepository;
    @Mock
    private VenueSportRepository venueSportRepository;
    @Mock
    private ReviewRepository reviewRepository;
    @Mock
    private SportRepository sportRepository;
    @Mock
    private OpeningIntervalRepository openingIntervalRepository;

    @InjectMocks
    private VenueService venueService;

    private VenueSearchService venueSearchService;

    private MockedStatic<LocalDateTime> dateTimes;
    private SearchVenuesRequest request;

    /**
     * Creates a valid group request with no individual coordinate pair.
     *
     * @author Andrew Hsu, Codex, James Chen, Codex
     */
    @BeforeEach
    void setUp() throws NoSuchMethodException {
        venueSearchService = BeanUtils.instantiateClass(
            VenueSearchService.class.getDeclaredConstructor(VenueService.class),
            venueService
        );
        dateTimes = mockStatic(LocalDateTime.class, CALLS_REAL_METHODS);
        dateTimes.when(() -> LocalDateTime.now(SEARCH_ZONE)).thenReturn(NOW);
        request = new SearchVenuesRequest();
        request.setCoordinates(List.of(location("40.00", "-73.00"), location("40.02", "-73.00")));
        request.setSportId(SPORT_ID);
        request.setDate(LocalDate.of(2026, 10, 27));
        request.setTime(LocalTime.NOON);
        request.setMaxDistance(3.0);
        request.setBudget(new BigDecimal("20.00"));
    }

    /**
     * Restores normal date-time behavior after each test.
     *
     * @author Andrew Hsu, Codex
     */
    @AfterEach
    void tearDown() {
        dateTimes.close();
    }

    /**
     * Returns individual distances and venue details for a one-member coordinate list.
     *
     * @author Andrew Hsu, Codex, James Chen, Codex
     */
    @Test
    void returnsIndividualDistancesForOneMember() {
        request.setCoordinates(List.of(location("40.00", "-73.00")));
        mockOpenVenues(List.of(offering(7L, 40.01, -73.00)));

        final List<VenueSearchResultResponse> groupResults = venueSearchService.searchVenues(
            request
        );

        assertThat(groupResults).hasSize(1);
        final VenueSearchResultResponse result = groupResults.getFirst();
        assertThat(result.getMemberDistancesKm().getFirst()).isCloseTo(1.111949, within(0.000001));
        assertThat(result.getMemberDistancesKm()).hasSize(1);
        assertThat(result.getVenueId()).isEqualTo(7L);
        assertThat(result.getName()).isEqualTo("Venue 7");
        assertThat(result.getHourlyPrice()).isEqualByComparingTo("20.00");
        assertThat(result.getIsIndoor()).isTrue();
    }

    /**
     * Excludes a venue outside the center radius even when it is at one member's location.
     *
     * @author Andrew Hsu, Codex, James Chen, Codex
     */
    @Test
    void excludesVenueNearOnlyOneMember() {
        request.setCoordinates(List.of(location("40.00", "-73.00"), location("40.04", "-73.00")));
        request.setMaxDistance(1.0);
        mockOfferings(List.of(offering(1L, 40.00, -73.00)));

        final List<VenueSearchResultResponse> results = venueSearchService.searchVenues(request);

        assertThat(results).isEmpty();
        verifyNoInteractions(openingIntervalRepository);
    }

    /**
     * Keeps member distances in input order.
     *
     * @author Andrew Hsu, Codex, James Chen, Codex
     */
    @Test
    void preservesMemberOrderWhenLocationsAreReversed() {
        request.setCoordinates(
            List.of(
                location("40.02", "-73.00"),
                location("40.00", "-73.00"),
                location("40.01", "-73.00")
            )
        );
        mockOpenVenues(List.of(offering(1L, 40.00, -73.00)));

        final List<VenueSearchResultResponse> forwardResults = venueSearchService.searchVenues(
            request
        );
        request.setCoordinates(request.getCoordinates().reversed());
        final List<VenueSearchResultResponse> reverseResults = venueSearchService.searchVenues(
            request
        );

        assertThat(forwardResults).hasSize(1);
        assertThat(reverseResults).hasSize(1);
        final VenueSearchResultResponse forward = forwardResults.getFirst();
        final VenueSearchResultResponse reverse = reverseResults.getFirst();
        assertThat(forward.getMemberDistancesKm()).hasSize(3);
        assertThat(forward.getMemberDistancesKm().get(0)).isCloseTo(2.223899, within(0.000001));
        assertThat(forward.getMemberDistancesKm().get(1)).isZero();
        assertThat(forward.getMemberDistancesKm().get(2)).isCloseTo(1.111949, within(0.000001));
        assertThat(reverse.getMemberDistancesKm()).containsExactlyElementsOf(
            forward.getMemberDistancesKm().reversed()
        );
    }

    /**
     * Supports the maximum valid group size with all members at a venue and a zero radius.
     *
     * @author Andrew Hsu, Codex, James Chen, Codex
     */
    @Test
    void supportsTenMembersAtZeroRadius() {
        request.setCoordinates(
            IntStream.range(0, 10).mapToObj(index -> location("40.00", "-73.00")).toList()
        );
        request.setMaxDistance(0.0);
        mockOpenVenues(List.of(offering(1L, 40.00, -73.00)));

        final List<VenueSearchResultResponse> results = venueSearchService.searchVenues(request);

        assertThat(results).hasSize(1);
        final VenueSearchResultResponse result = results.getFirst();
        assertThat(result.getMemberDistancesKm()).hasSize(10).containsOnly(0.0);
    }

    /**
     * Rejects an unknown sport before retrieving group search candidates.
     *
     * @author Andrew Hsu, Codex, James Chen, Codex
     */
    @Test
    void rejectsUnknownSport() {
        when(sportRepository.existsById(SPORT_ID)).thenReturn(false);

        assertThatExceptionOfType(VenueException.class).isThrownBy(
            () -> venueSearchService.searchVenues(request)
        ).satisfies(exception -> {
            assertThat(exception.getCode()).isEqualTo("sport.not_found");
            assertThat(exception.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        });
        verifyNoInteractions(venueSportRepository, openingIntervalRepository);
    }

    /**
     * Checks alternative searches for the same group and fixed clock as regular searches.
     *
     * @author Andrew Hsu, Codex
     */
    @Nested
    class Alternatives {
        private SearchAlternativeVenuesRequest alternativeRequest;

        @BeforeEach
        void setUpAlternativeRequest() {
            alternativeRequest = Beans.create(SearchAlternativeVenuesRequest.class, it -> {
                it.setCoordinates(request.getCoordinates());
                it.setSportId(request.getSportId());
                it.setDate(request.getDate());
                it.setTime(request.getTime());
                it.setMaxDistance(request.getMaxDistance());
                it.setBudget(request.getBudget());
            });
        }

        @Test
        void keepsOriginalConstraintsAndExcludesVenuesWithoutHours() {
            alternativeRequest.setAllowedChanges(Set.of(SearchConstraint.DATE));
            final VenueSport openVenue = offering(1L, 40.00, -73.00);
            mockOfferings(List.of(openVenue, offering(2L, 40.00, -73.00)));
            when(openingIntervalRepository.findByVenueIdIn(List.of(1L, 2L))).thenReturn(
                List.of(interval(openVenue, DayOfWeek.TUESDAY, LocalTime.NOON, LocalTime.of(13, 0)))
            );

            final var alternatives = venueSearchService.searchAlternatives(alternativeRequest);

            assertThat(alternatives).singleElement().satisfies(alternative -> {
                assertThat(alternative.getVenueSearchResult().getVenueId()).isEqualTo(1L);
                assertThat(alternative.getDate()).isEqualTo(request.getDate());
                assertThat(alternative.getTime()).isEqualTo(request.getTime());
                assertThat(alternative.getMaxDistance()).isEqualTo(request.getMaxDistance());
                assertThat(alternative.getBudget()).isEqualByComparingTo(request.getBudget());
                assertThat(alternative.getNumChangedConstraint()).isZero();
                assertThat(alternative.getDateTimeDifferenceInMinutes()).isZero();
            });
        }

        @Test
        void suggestsOnlyTheIncreasesRequiredForAnOpenVenue() {
            alternativeRequest.setAllowedChanges(
                Set.of(
                    SearchConstraint.DATE,
                    SearchConstraint.TIME,
                    SearchConstraint.MAX_DISTANCE,
                    SearchConstraint.BUDGET
                )
            );
            final VenueSport offering = offering(1L, 40.04, -73.00);
            offering.setPrice(new BigDecimal("27.50"));
            mockOfferings(List.of(offering), new BigDecimal("40.00"));
            when(openingIntervalRepository.findByVenueIdIn(List.of(1L))).thenReturn(
                List.of(
                    interval(
                        offering,
                        DayOfWeek.WEDNESDAY,
                        LocalTime.of(13, 0),
                        LocalTime.of(14, 0)
                    )
                )
            );

            final var alternatives = venueSearchService.searchAlternatives(alternativeRequest);

            assertThat(alternatives).singleElement().satisfies(alternative -> {
                assertThat(alternative.getVenueSearchResult().getVenueId()).isEqualTo(1L);
                assertThat(alternative.getDate()).isEqualTo(request.getDate().plusDays(1));
                assertThat(alternative.getTime()).isEqualTo(LocalTime.of(13, 0));
                assertThat(alternative.getMaxDistance()).isCloseTo(4.447797, within(0.000001));
                assertThat(alternative.getAverageDistance()).isCloseTo(3.335848, within(0.000001));
                assertThat(alternative.getBudget()).isEqualByComparingTo("27.50");
                assertThat(alternative.getNumChangedConstraint()).isEqualTo(4);
                assertThat(alternative.getDateTimeDifferenceInMinutes()).isEqualTo(1500L);
            });
        }

        @Test
        void rejectsOfferingsOutsideTheExtendedRadius() {
            alternativeRequest.setAllowedChanges(Set.of(SearchConstraint.MAX_DISTANCE));
            mockOfferings(List.of(offering(1L, 40.08, -73.00)));

            assertThatExceptionOfType(VenueException.class).isThrownBy(
                () -> venueSearchService.searchAlternatives(alternativeRequest)
            ).satisfies(exception -> {
                assertThat(exception.getCode()).isEqualTo("venue.no_nearby_venues");
                assertThat(exception.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
            });
            verifyNoInteractions(openingIntervalRepository);
        }

        @ParameterizedTest
        @CsvSource({ "00:30, 00:30, 01:30, 02:30", "23:30, 21:30, 22:30, 23:30" })
        void keepsTimeOnlySuggestionsOnTheRequestedDay(
            final LocalTime requestedTime,
            final LocalTime first,
            final LocalTime second,
            final LocalTime third
        ) {
            alternativeRequest.setAllowedChanges(Set.of(SearchConstraint.TIME));
            alternativeRequest.setTime(requestedTime);
            final LocalDate date = request.getDate();

            final var suggestions = venueSearchService.suggestDateTimes(alternativeRequest);

            assertThat(suggestions).containsExactly(
                date.atTime(first),
                date.atTime(second),
                date.atTime(third)
            );
        }

        @Test
        void includesTheCurrentTimeAndOmitsEarlierSuggestions() {
            alternativeRequest.setAllowedChanges(
                Set.of(SearchConstraint.DATE, SearchConstraint.TIME)
            );
            alternativeRequest.setDate(NOW.toLocalDate());
            alternativeRequest.setTime(NOW.toLocalTime());

            final var suggestions = venueSearchService.suggestDateTimes(alternativeRequest);

            assertThat(suggestions).hasSize(18).startsWith(NOW, NOW.plusHours(1), NOW.plusHours(2))
                .endsWith(NOW.plusDays(3).plusHours(2)).allMatch(
                    suggestion -> !suggestion.isBefore(NOW)
                );
        }

        @Test
        void ranksAndLimitsAlternatives() {
            alternativeRequest.setAllowedChanges(Set.of(SearchConstraint.TIME));
            mockOpenVenues(
                List.of(
                    offering(7L, 40.00, -73.00),
                    offering(3L, 40.025, -73.00),
                    offering(2L, 40.00, -73.00)
                )
            );

            final var alternatives = venueSearchService.searchAlternatives(alternativeRequest);

            assertThat(alternatives).extracting(
                AlternativeVenueResponse::getDateTimeDifferenceInMinutes
            ).containsExactly(0L, 0L, 0L, 60L, 60L, 60L, 60L, 60L, 60L, 120L);
            assertThat(alternatives.subList(0, 3)).extracting(
                alternative -> alternative.getVenueSearchResult().getVenueId()
            ).containsExactly(2L, 7L, 3L);
        }
    }

    /**
     * Supplies repository results already filtered by sport and budget.
     *
     * @author Andrew Hsu, Codex
     */
    private void mockOfferings(final List<VenueSport> offerings) {
        mockOfferings(offerings, request.getBudget());
    }

    private void mockOfferings(final List<VenueSport> offerings, final BigDecimal budget) {
        when(sportRepository.existsById(SPORT_ID)).thenReturn(true);
        when(venueSportRepository.findBySportIdAndPriceLessThanEqual(SPORT_ID, budget)).thenReturn(
            offerings
        );
    }

    /**
     * Supplies open venues that are within the configured radius.
     *
     * @author Andrew Hsu, Codex
     */
    private void mockOpenVenues(final List<VenueSport> offerings) {
        mockOfferings(offerings);
        when(
            openingIntervalRepository.findByVenueIdIn(
                offerings.stream().map(offering -> offering.getVenue().getId()).toList()
            )
        ).thenReturn(
            offerings.stream().map(
                offering -> interval(
                    offering,
                    DayOfWeek.TUESDAY,
                    LocalTime.of(9, 0),
                    LocalTime.of(17, 0)
                )
            ).toList()
        );
    }

    private static OpeningInterval interval(
        final VenueSport offering,
        final DayOfWeek day,
        final LocalTime opens,
        final LocalTime closes
    ) {
        return Beans.create(OpeningInterval.class, it -> {
            it.setVenue(offering.getVenue());
            it.setDayOfWeek(day);
            it.setOpensAt(opens);
            it.setClosesAt(closes);
        });
    }

    /**
     * Creates one member location with double-precision coordinates.
     *
     * @author Andrew Hsu, Codex, James Chen, Codex
     */
    private static EarthCoordinate location(final String latitude, final String longitude) {
        return Beans.create(EarthCoordinate.class, it -> {
            it.setLatitude(Double.valueOf(latitude));
            it.setLongitude(Double.valueOf(longitude));
        });
    }

    /**
     * Creates an affordable offering at the specified coordinates.
     *
     * @author Andrew Hsu, Codex
     */
    private static VenueSport offering(
        final Long id,
        final double latitude,
        final double longitude
    ) {
        final Venue venue = new Venue();
        venue.setId(id);
        venue.setName("Venue " + id);
        venue.setLatitude(latitude);
        venue.setLongitude(longitude);
        final VenueSport offering = new VenueSport();
        offering.setVenue(venue);
        offering.setPrice(new BigDecimal("20.00"));
        offering.setIsIndoor(true);
        return offering;
    }
}
