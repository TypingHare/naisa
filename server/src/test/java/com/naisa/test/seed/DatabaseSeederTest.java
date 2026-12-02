package com.naisa.test.seed;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;

import com.naisa.model.entity.Client;
import com.naisa.model.entity.CrowdReport;
import com.naisa.model.entity.OpeningInterval;
import com.naisa.model.entity.Review;
import com.naisa.model.entity.Sport;
import com.naisa.model.entity.Venue;
import com.naisa.model.entity.VenueSport;
import com.naisa.repository.ClientRepository;
import com.naisa.repository.CrowdReportRepository;
import com.naisa.repository.OpeningIntervalRepository;
import com.naisa.repository.ReviewRepository;
import com.naisa.repository.SportRepository;
import com.naisa.repository.VenueRepository;
import com.naisa.repository.VenueSportRepository;
import com.naisa.util.Beans;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies repeatable seeder generation and the constraints between generated records.
 *
 * @author Vincent Lai, Codex
 */
class DatabaseSeederTest {
    private static final long SEED = 471L;
    private static final int SEED_COUNT = 100;

    private ClientRepository clientRepository;
    private VenueRepository venueRepository;
    private SportRepository sportRepository;
    private VenueSportRepository venueSportRepository;
    private final OpeningIntervalRepository intervalRepository = mock(
        OpeningIntervalRepository.class
    );
    private final ReviewRepository reviewRepository = mock(ReviewRepository.class);
    private final CrowdReportRepository crowdRepository = mock(CrowdReportRepository.class);
    private List<Client> clients;
    private List<Venue> venues;
    private List<Sport> sports;
    private List<VenueSport> venueSports;
    private ClientDatabaseSeeder clientSeeder;
    private VenueDatabaseSeeder venueSeeder;
    private SportDatabaseSeeder sportSeeder;
    private VenueSportDatabaseSeeder venueSportSeeder;
    private OpeningIntervalDatabaseSeeder openingIntervalSeeder;
    private ReviewDatabaseSeeder reviewSeeder;
    private CrowdReportDatabaseSeeder crowdReportSeeder;

    @BeforeEach
    void setUp() {
        clientRepository = mock(ClientRepository.class);
        venueRepository = mock(VenueRepository.class);
        sportRepository = mock(SportRepository.class);
        venueSportRepository = mock(VenueSportRepository.class);
        clients = new ArrayList<>();
        venues = new ArrayList<>();
        sports = new ArrayList<>();
        for (long id = 1; id <= SEED_COUNT; id++) {
            final long entityId = id;
            clients.add(Beans.create(Client.class, it -> it.setId(entityId)));
            venues.add(Beans.create(Venue.class, it -> it.setId(entityId)));
            sports.add(Beans.create(Sport.class, it -> it.setId(entityId)));
        }
        when(clientRepository.findAll(Sort.by("id"))).thenReturn(clients);
        when(venueRepository.findAll(Sort.by("id"))).thenReturn(venues);
        when(sportRepository.findAll(Sort.by("id"))).thenReturn(sports);

        clientSeeder = new ClientDatabaseSeeder(clientRepository);
        venueSeeder = new VenueDatabaseSeeder(clientRepository, venueRepository);
        sportSeeder = new SportDatabaseSeeder(sportRepository);
        venueSportSeeder = new VenueSportDatabaseSeeder(
            venueRepository,
            sportRepository,
            venueSportRepository
        );
        venueSports = venueSportSeeder.generateEntities(SEED, SEED_COUNT);
        when(venueSportRepository.findAll(Sort.by("id"))).thenReturn(venueSports);
        openingIntervalSeeder = new OpeningIntervalDatabaseSeeder(
            venueRepository,
            intervalRepository
        );
        reviewSeeder = new ReviewDatabaseSeeder(
            clientRepository,
            venueSportRepository,
            reviewRepository
        );
        crowdReportSeeder = new CrowdReportDatabaseSeeder(
            clientRepository,
            venueSportRepository,
            crowdRepository
        );
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 1, 100 })
    void generatesRequestedCountReproducibly(final int count) {
        for (final DatabaseSeeder<?> seeder : seeders()) {
            final List<?> entities = seeder.generateEntities(SEED, count);
            assertThat(entities).as(seeder.getClass().getSimpleName()).hasSize(count);
            assertThat(entities).as(seeder.getClass().getSimpleName()).usingRecursiveComparison()
                .isEqualTo(seeder.generateEntities(SEED, count));
        }
    }

    @Test
    void changesGeneratedDataWhenSeedChanges() {
        for (final DatabaseSeeder<?> seeder : seeders()) {
            assertThat(seeder.generateEntities(SEED, 10)).usingRecursiveComparison().isNotEqualTo(
                seeder.generateEntities(SEED + 1, 10)
            );
        }
    }

    @Test
    void generatesNoEntitiesWithoutParentsWhenCountIsZero() {
        when(clientRepository.findAll(Sort.by("id"))).thenReturn(List.of());
        when(venueRepository.findAll(Sort.by("id"))).thenReturn(List.of());
        when(sportRepository.findAll(Sort.by("id"))).thenReturn(List.of());
        when(venueSportRepository.findAll(Sort.by("id"))).thenReturn(List.of());
        for (final DatabaseSeeder<?> seeder : seeders()) {
            assertThat(seeder.generateEntities(SEED, 0)).isEmpty();
        }
    }

    @Test
    void generatesCredentialsAndVenuesOwnedByExistingClients() {
        assertThat(clientSeeder.generateEntities(SEED, 100)).extracting(Client::getApiKey)
            .doesNotHaveDuplicates().allSatisfy(key -> assertThat(key).matches("[a-zA-Z0-9]{36}"));
        for (final Venue venue : venueSeeder.generateEntities(SEED, 100)) {
            assertThat(venue.getCreatedByClient()).isIn(clients);
            assertThat(venue.getName()).isNotBlank();
            assertThat(venue.getAddress()).isNotBlank();
            assertThat(venue.getLatitude()).isBetween(40.49, 40.92);
            assertThat(venue.getLongitude()).isBetween(-74.26, -73.70);
            assertThat(venue.getTimezone()).isEqualTo("America/New_York");
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 3 })
    void persistsTheGeneratedBatch(final int count) {
        assertBatchSaved(clientSeeder, clientRepository, count);
        assertBatchSaved(venueSeeder, venueRepository, count);
        assertBatchSaved(sportSeeder, sportRepository, count);
        assertBatchSaved(venueSportSeeder, venueSportRepository, count);
        assertBatchSaved(openingIntervalSeeder, intervalRepository, count);
        assertBatchSaved(reviewSeeder, reviewRepository, count);
        assertBatchSaved(crowdReportSeeder, crowdRepository, count);
    }

    private static <T> void assertBatchSaved(
        final DatabaseSeeder<T> seeder,
        final JpaRepository<T, Long> repository,
        final int count
    ) {
        final List<T> expected = seeder.generateEntities(SEED, count);
        seeder.generateAndSeed(SEED, count);
        final ArgumentCaptor<List<T>> batch = ArgumentCaptor.captor();
        verify(repository).saveAll(batch.capture());
        assertThat(batch.getValue()).usingRecursiveComparison().isEqualTo(expected);
    }

    @Test
    void keepsSportNamesWithinTheDatabaseLimit() {
        for (final Sport sport : sportSeeder.generateEntities(SEED, 100)) {
            assertThat(sport.getName()).isNotBlank().hasSizeLessThanOrEqualTo(32);
            assertThat(sport.getId()).isNull();
        }
    }

    @Test
    void generatesMultipleChildrenForSeededParents() {
        // Startup requests the same number of rows from every seeder.
        assertSharedParent(
            venueSeeder.generateEntities(SEED, SEED_COUNT),
            Venue::getCreatedByClient
        );
        assertSharedParent(venueSports, VenueSport::getVenue);
        assertSharedParent(venueSports, VenueSport::getSport);
        assertSharedParent(
            openingIntervalSeeder.generateEntities(SEED, SEED_COUNT),
            OpeningInterval::getVenue
        );

        final List<Review> reviews = reviewSeeder.generateEntities(SEED, SEED_COUNT);
        assertSharedParent(reviews, Review::getClient);
        assertSharedParent(reviews, Review::getVenue);
        assertSharedParent(reviews, Review::getSport);

        final List<CrowdReport> reports = crowdReportSeeder.generateEntities(SEED, SEED_COUNT);
        assertSharedParent(reports, CrowdReport::getClient);
        assertSharedParent(reports, CrowdReport::getVenue);
        assertSharedParent(reports, CrowdReport::getSport);
    }

    private static <T, P> void assertSharedParent(
        final List<T> children,
        final Function<T, P> parent
    ) {
        final List<P> parents = children.stream().map(parent).filter(Objects::nonNull).toList();
        assertThat(new HashSet<>(parents)).hasSizeLessThan(parents.size());
    }

    @Test
    void threeOfferingsIncludeASharedSportAndAMultisportVenue() {
        final List<VenueSport> offerings = venueSportSeeder.generateEntities(SEED, 3);
        assertSharedParent(offerings, VenueSport::getVenue);
        assertSharedParent(offerings, VenueSport::getSport);
    }

    @ParameterizedTest
    @CsvSource({ "0, 0", "0, 3", "2, 0", "1, 3", "3, 1", "2, 3", "3, 2", "10, 10" })
    void generatesEveryDistinctPairWithoutDuplicates(final int venueCount, final int sportCount) {
        final List<Venue> availableVenues = venues.subList(0, venueCount);
        final List<Sport> availableSports = sports.subList(0, sportCount);
        when(venueRepository.findAll(Sort.by("id"))).thenReturn(availableVenues);
        when(sportRepository.findAll(Sort.by("id"))).thenReturn(availableSports);
        final int capacity = venueCount * sportCount;
        final List<VenueSport> entities = venueSportSeeder.generateEntities(SEED, capacity);
        assertThat(entities).hasSize(capacity);
        assertThat(entities).extracting(it -> List.of(it.getVenue().getId(), it.getSport().getId()))
            .doesNotHaveDuplicates();
        for (final VenueSport venueSport : entities) {
            assertThat(venueSport.getVenue()).isIn(availableVenues);
            assertThat(venueSport.getSport()).isIn(availableSports);
            assertThat(venueSport.getPrice()).isNotNegative();
            assertThat(venueSport.getPrice().scale()).isEqualTo(2);
            assertThat(venueSport.getIsIndoor()).isNotNull();
            assertThat(venueSport.getHasLighting()).isNotNull();
        }
        assertThrows(
            IllegalArgumentException.class,
            () -> venueSportSeeder.generateEntities(SEED, capacity + 1)
        );
    }

    @Test
    void generatesOpeningTimesBeforeClosingTimes() {
        final List<OpeningInterval> entities = openingIntervalSeeder.generateEntities(SEED, 10);
        for (final OpeningInterval interval : entities) {
            assertThat(interval.getVenue()).isIn(venues);
            assertThat(interval.getDayOfWeek()).isNotNull();
            assertThat(interval.getOpensAt()).isBefore(interval.getClosesAt());
        }
    }

    @Test
    void generatesValidReviewScopesAndRatings() {
        final List<Review> entities = reviewSeeder.generateEntities(SEED, 100);
        assertThat(entities).extracting(Review::getExternalUserId).doesNotHaveDuplicates();
        assertThat(entities).anyMatch(it -> it.getSport() == null).anyMatch(
            it -> it.getSport() != null
        );
        for (final Review review : entities) {
            assertThat(review.getClient()).isIn(clients);
            assertThat(review.getExternalUserId()).isNotBlank().hasSizeLessThanOrEqualTo(128);
            assertThat(review.getRating()).isBetween((short) 1, (short) 5);
            assertValidScope(review.getVenue(), review.getSport());
            assertThat(review.getCommentContent()).isNotBlank();
            assertThat(review.getCreatedAt()).isNull();
            assertThat(review.getUpdatedAt()).isNull();
        }
    }

    @Test
    void generatesValidCrowdReportScopesAndLevels() {
        final Set<String> levels = Set.of("EMPTY", "LIGHT", "MODERATE", "BUSY", "PACKED");
        final List<CrowdReport> entities = crowdReportSeeder.generateEntities(SEED, 100);
        assertThat(entities).anyMatch(it -> it.getSport() == null).anyMatch(
            it -> it.getSport() != null
        );
        assertThat(entities).extracting(CrowdReport::getCrowdLevel).containsAll(levels);
        for (final CrowdReport report : entities) {
            assertThat(report.getClient()).isIn(clients);
            assertThat(report.getExternalUserId()).isNotBlank().hasSizeLessThanOrEqualTo(128);
            assertValidScope(report.getVenue(), report.getSport());
            assertThat(report.getCrowdLevel()).isIn(levels);
            assertThat(report.getCreatedAt()).isNull();
        }
    }

    private List<DatabaseSeeder<?>> seeders() {
        return List.of(
            clientSeeder,
            venueSeeder,
            sportSeeder,
            venueSportSeeder,
            openingIntervalSeeder,
            reviewSeeder,
            crowdReportSeeder
        );
    }

    private void assertValidScope(final Venue venue, final Sport sport) {
        assertThat(venue).isIn(venues);
        if (sport != null) {
            assertThat(venueSports).anyMatch(
                it -> it.getVenue().getId().equals(venue.getId()) && it.getSport().getId().equals(
                    sport.getId()
                )
            );
        }
    }
}
