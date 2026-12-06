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
import com.naisa.util.Resources.WithId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies repeatable seeder generation and the constraints between generated records.
 *
 * @author Vincent Lai, Codex, Vincent Lai, Gemini
 */
class DatabaseSeederTest {
    private static final long SEED = 471L;
    private static final int SEED_COUNT = 100;

    private ClientRepository clientRepository;
    private VenueRepository venueRepository;
    private SportRepository sportRepository;
    private VenueSportRepository venueSportRepository;
    private OpeningIntervalRepository openingIntervalRepository;
    private ReviewRepository reviewRepository;
    private CrowdReportRepository crowdReportRepository;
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
        sportSeeder = new SportDatabaseSeeder(sportRepository);
        sports = sportSeeder.generateEntities(SEED, SEED_COUNT);
        for (int i = 0; i < SEED_COUNT; i++) {
            final long entityId = i + 1L;
            clients.add(Beans.create(Client.class, it -> it.setId(entityId)));
            venues.add(Beans.create(Venue.class, it -> it.setId(entityId)));
            sports.get(i).setId(entityId);
        }
        when(clientRepository.findAll(Sort.by("id"))).thenReturn(clients);
        when(venueRepository.findAll(Sort.by("id"))).thenReturn(venues);
        when(sportRepository.findAll(Sort.by("id"))).thenReturn(sports);

        clientSeeder = new ClientDatabaseSeeder(clientRepository);
        venueSeeder = new VenueDatabaseSeeder(clientRepository, venueRepository);
        venueSportSeeder = new VenueSportDatabaseSeeder(
            venueRepository,
            sportRepository,
            venueSportRepository
        );
        venueSports = venueSportSeeder.generateEntities(SEED, SEED_COUNT);
        when(venueSportRepository.findAll(Sort.by("id"))).thenReturn(venueSports);
        openingIntervalRepository = mock(OpeningIntervalRepository.class);
        reviewRepository = mock(ReviewRepository.class);
        crowdReportRepository = mock(CrowdReportRepository.class);
        openingIntervalSeeder = new OpeningIntervalDatabaseSeeder(
            venueRepository,
            openingIntervalRepository
        );
        reviewSeeder = new ReviewDatabaseSeeder(
            clientRepository,
            venueSportRepository,
            reviewRepository
        );
        crowdReportSeeder = new CrowdReportDatabaseSeeder(
            clientRepository,
            venueSportRepository,
            crowdReportRepository
        );
    }

    @Test
    void generatesRequestedCountReproducibly() {
        final int count = 7;
        for (final DatabaseSeeder<?> seeder : seeders()) {
            final List<?> entities = seeder.generateEntities(SEED, count);
            assertThat(entities).as(seeder.getClass().getSimpleName()).hasSize(count);
            assertThat(entities).as(seeder.getClass().getSimpleName()).usingRecursiveComparison()
                .isEqualTo(seeder.generateEntities(SEED, count)).isNotEqualTo(
                    seeder.generateEntities(SEED + 1, count)
                );
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 1 })
    void handlesEmptyAndSingleRowSeeds(final int count) {
        when(clientRepository.findAll(Sort.by("id"))).thenReturn(clients.subList(0, count));
        when(venueRepository.findAll(Sort.by("id"))).thenReturn(venues.subList(0, count));
        when(sportRepository.findAll(Sort.by("id"))).thenReturn(sports.subList(0, count));
        when(venueSportRepository.findAll(Sort.by("id"))).thenReturn(venueSports.subList(0, count));
        for (final DatabaseSeeder<?> seeder : seeders()) {
            assertThat(seeder.generateEntities(SEED, count)).as(seeder.getClass().getSimpleName())
                .hasSize(count);
        }
    }

    /**
     * Verifies that {@code generateAndSeed} saves the exact generated batch for every seeder.
     *
     * @author Vincent Lai, Gemini
     */
    @ParameterizedTest
    @ValueSource(ints = { 0, 3 })
    void persistsGeneratedBatch(final int count) {
        assertBatchSaved(clientSeeder, clientRepository, count);
        assertBatchSaved(venueSeeder, venueRepository, count);
        assertBatchSaved(sportSeeder, sportRepository, count);
        assertBatchSaved(venueSportSeeder, venueSportRepository, count);
        assertBatchSaved(openingIntervalSeeder, openingIntervalRepository, count);
        assertBatchSaved(reviewSeeder, reviewRepository, count);
        assertBatchSaved(crowdReportSeeder, crowdReportRepository, count);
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
    void generatesCredentialsAndVenuesOwnedByExistingClients() {
        assertThat(clientSeeder.generateEntities(SEED, SEED_COUNT)).extracting(Client::getApiKey)
            .doesNotHaveDuplicates().allSatisfy(key -> assertThat(key).matches("[a-zA-Z0-9]{36}"));
        final List<Venue> generatedVenues = venueSeeder.generateEntities(SEED, SEED_COUNT);
        assertSharedParent(
            "venues owned by one client",
            generatedVenues,
            Venue::getCreatedByClient
        );
        for (final Venue venue : generatedVenues) {
            assertThat(venue.getCreatedByClient()).isIn(clients);
            assertThat(venue.getName()).isNotBlank();
            assertThat(venue.getAddress()).isNotBlank();
            assertThat(venue.getLatitude()).isBetween(40.49, 40.92);
            assertThat(venue.getLongitude()).isBetween(-74.26, -73.70);
            assertThat(venue.getTimezone()).isEqualTo("America/New_York");
        }
    }

    @Test
    void keepsSportNamesWithinTheDatabaseLimit() {
        for (final Sport sport : sports) {
            assertThat(sport.getName()).isNotBlank().hasSizeLessThanOrEqualTo(32);
        }
    }

    private static <T> void assertSharedParent(
        final String relationship,
        final List<T> children,
        final Function<T, WithId> parent
    ) {
        final List<Long> ids = children.stream().map(parent).filter(Objects::nonNull).map(
            WithId::getId
        ).toList();
        assertThat(new HashSet<>(ids)).as(relationship).hasSizeLessThan(ids.size());
    }

    @ParameterizedTest
    @ValueSource(ints = { 3, SEED_COUNT })
    void sharesSportsAndOffersDifferentSportsAtOneVenue(final int count) {
        when(venueRepository.findAll(Sort.by("id"))).thenReturn(venues.subList(0, count));
        when(sportRepository.findAll(Sort.by("id"))).thenReturn(sports.subList(0, count));
        final List<VenueSport> offerings = venueSportSeeder.generateEntities(SEED, count);
        assertThat(offerings).hasSize(count).extracting(
            offering -> tuple(offering.getVenue().getId(), offering.getSport().getName())
        ).doesNotHaveDuplicates();
        assertSharedParent("different sports at one venue", offerings, VenueSport::getVenue);
        assertSharedParent("different venues offering one sport", offerings, VenueSport::getSport);
    }

    @ParameterizedTest
    @CsvSource({ "0, 3", "3, 0", "1, 3", "3, 1", "3, 7", "7, 3" })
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
            assertThat(venueSport.getPrice().scale()).isLessThanOrEqualTo(2);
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
        final List<Review> entities = reviewSeeder.generateEntities(SEED, SEED_COUNT);
        assertSharedParent("reviews for one client", entities, Review::getClient);
        assertSharedParent("reviews for one sport", entities, Review::getSport);
        assertThat(entities).extracting(Review::getExternalUserId).doesNotHaveDuplicates();
        assertThat(entities).anyMatch(it -> it.getSport() == null);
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
        final List<CrowdReport> entities = crowdReportSeeder.generateEntities(SEED, SEED_COUNT);
        assertSharedParent("crowd reports for one client", entities, CrowdReport::getClient);
        assertSharedParent("crowd reports for one sport", entities, CrowdReport::getSport);
        assertThat(entities).anyMatch(it -> it.getSport() == null);
        assertThat(entities).extracting(CrowdReport::getCrowdLevel).containsOnlyElementsOf(levels);
        for (final CrowdReport report : entities) {
            assertThat(report.getClient()).isIn(clients);
            assertThat(report.getExternalUserId()).isNotBlank().hasSizeLessThanOrEqualTo(128);
            assertValidScope(report.getVenue(), report.getSport());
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
