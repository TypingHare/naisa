package com.naisa.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.naisa.exception.CrowdException;
import com.naisa.exception.VenueException;
import com.naisa.model.dto.ReportCrowdRequest;
import com.naisa.model.entity.Client;
import com.naisa.model.entity.CrowdReport;
import com.naisa.model.entity.Sport;
import com.naisa.model.entity.Venue;
import com.naisa.model.entity.VenueSport;
import com.naisa.model.vo.CrowdStatusResponse;
import com.naisa.repository.CrowdReportRepository;
import com.naisa.util.Beans;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link CrowdReportService}.
 *
 * <p>
 * Repositories and {@link VenueService} are replaced with Mockito mocks, so no database is needed.
 * Tests are grouped by the service method they exercise.
 *
 * @author Emily Wang, Claude Code
 */
@ExtendWith(MockitoExtension.class)
class CrowdReportServiceTest {
    private static final Long VENUE_ID = 1L;
    private static final Long SPORT_ID = 2L;

    @Mock
    private CrowdReportRepository crowdReportRepository;
    @Mock
    private VenueService venueService;

    @InjectMocks
    private CrowdReportService crowdReportService;

    /** Tests for {@link CrowdReportService#reportCrowd}. */
    @Nested
    @DisplayName("reportCrowd")
    class ReportCrowd {
        private Client client;
        private Venue venue;
        private ReportCrowdRequest request;

        @BeforeEach
        void setUp() {
            client = new Client();
            client.setId(10L);
            venue = new Venue();
            venue.setId(VENUE_ID);

            request = new ReportCrowdRequest();
            request.setExternalUserId("user-1");
            request.setCrowdLevel("BUSY");
        }

        /** Makes the mocked repository return the saved report with an ID and a creation time. */
        private void mockSave() {
            when(crowdReportRepository.saveAndFlush(any(CrowdReport.class))).thenAnswer(
                invocation -> {
                    final CrowdReport saved = invocation.getArgument(0);
                    saved.setId(100L);
                    saved.setCreatedAt(Instant.parse("2026-10-24T12:00:00Z"));
                    return saved;
                }
            );
        }

        @Test
        @DisplayName("saves a venue-wide report when no sport is given")
        void savesVenueWideReport() {
            when(venueService.getVenue(VENUE_ID)).thenReturn(venue);
            mockSave();

            final CrowdReport savedReport = crowdReportService.reportCrowd(
                client,
                VENUE_ID,
                request
            );

            final ArgumentCaptor<CrowdReport> captor = ArgumentCaptor.forClass(CrowdReport.class);
            verify(crowdReportRepository).saveAndFlush(captor.capture());
            final CrowdReport saved = captor.getValue();
            assertSame(client, saved.getClient());
            assertSame(venue, saved.getVenue());
            assertNull(saved.getSport());
            assertEquals("user-1", saved.getExternalUserId());
            assertEquals("BUSY", saved.getCrowdLevel());
            verify(venueService, never()).getVenueSport(any(), any());

            assertEquals(100L, savedReport.getId());
            assertEquals("BUSY", savedReport.getCrowdLevel());
            assertEquals(Instant.parse("2026-10-24T12:00:00Z"), savedReport.getCreatedAt());
        }

        @Test
        @DisplayName("attaches the sport when the venue offers it")
        void savesSportReport() {
            final Sport sport = new Sport();
            sport.setId(SPORT_ID);
            request.setSportId(SPORT_ID);
            when(venueService.getVenue(VENUE_ID)).thenReturn(venue);
            final VenueSport venueSport = Beans.create(VenueSport.class, it -> {
                it.setSport(sport);
            });
            when(venueService.getVenueSport(VENUE_ID, SPORT_ID)).thenReturn(venueSport);
            mockSave();

            crowdReportService.reportCrowd(client, VENUE_ID, request);

            final ArgumentCaptor<CrowdReport> captor = ArgumentCaptor.forClass(CrowdReport.class);
            verify(crowdReportRepository).saveAndFlush(captor.capture());
            assertSame(sport, captor.getValue().getSport());
        }

        @Test
        @DisplayName("throws venue.not_found when the venue does not exist")
        void rejectsUnknownVenue() {
            when(venueService.getVenue(VENUE_ID)).thenThrow(VenueException.NOT_FOUND.clone());

            final VenueException exception = assertThrows(
                VenueException.class,
                () -> crowdReportService.reportCrowd(client, VENUE_ID, request)
            );

            assertEquals("venue.not_found", exception.getCode());
            verify(crowdReportRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("throws venue.sport_not_offered when the venue does not offer the sport")
        void rejectsSportNotOffered() {
            request.setSportId(SPORT_ID);
            when(venueService.getVenue(VENUE_ID)).thenReturn(venue);
            when(venueService.getVenueSport(VENUE_ID, SPORT_ID)).thenThrow(
                VenueException.SPORT_NOT_OFFERED.clone()
            );

            final VenueException exception = assertThrows(
                VenueException.class,
                () -> crowdReportService.reportCrowd(client, VENUE_ID, request)
            );

            assertEquals("venue.sport_not_offered", exception.getCode());
            verify(crowdReportRepository, never()).saveAndFlush(any());
        }
    }

    /** Tests for {@link CrowdReportService#getCrowdStatus}. */
    @Nested
    @DisplayName("getCrowdStatus")
    class GetCrowdStatus {

        @Test
        @DisplayName("returns UNKNOWN when there are no recent reports")
        void returnsUnknownWithoutReports() {
            when(crowdReportRepository.findLatestReports(eq(VENUE_ID), isNull(), any())).thenReturn(
                List.of()
            );

            final CrowdStatusResponse status = crowdReportService.getCrowdStatus(VENUE_ID, null);

            assertEquals(VENUE_ID, status.getVenueId());
            assertEquals("UNKNOWN", status.getSource());
            assertEquals(0, status.getReportCount());
            assertNull(status.getCrowdLevel());
            assertNull(status.getLatestReportAt());
        }

        @Test
        @DisplayName("throws venue.not_found when the venue does not exist")
        void rejectsUnknownVenue() {
            when(venueService.getVenue(VENUE_ID)).thenThrow(VenueException.NOT_FOUND.clone());

            final VenueException exception = assertThrows(
                VenueException.class,
                () -> crowdReportService.getCrowdStatus(VENUE_ID, null)
            );

            assertEquals("venue.not_found", exception.getCode());
        }

        @Test
        @DisplayName("throws venue.sport_not_offered when the venue does not offer the sport")
        void rejectsSportNotOffered() {
            when(venueService.getVenueSport(VENUE_ID, SPORT_ID)).thenThrow(
                VenueException.SPORT_NOT_OFFERED.clone()
            );

            final VenueException exception = assertThrows(
                VenueException.class,
                () -> crowdReportService.getCrowdStatus(VENUE_ID, SPORT_ID)
            );

            assertEquals("venue.sport_not_offered", exception.getCode());
        }
    }

    /**
     * Tests for the weighted calculation in {@link CrowdReportService#getCrowdStatus}. The
     * 120-minute window and per-reporter filtering live in the repository query and are covered by
     * integration tests.
     *
     * @author Emily Wang, Claude Code
     */
    @Nested
    @DisplayName("getCrowdStatus calculation")
    class CrowdStatusCalculation {
        private Sport sport;

        @BeforeEach
        void setUp() {
            sport = new Sport();
            sport.setId(SPORT_ID);
        }

        private CrowdReport report(
            final String level,
            final long minutesAgo,
            final boolean withSport
        ) {
            return Beans.create(CrowdReport.class, it -> {
                it.setCrowdLevel(level);
                it.setCreatedAt(Instant.now().minus(minutesAgo, ChronoUnit.MINUTES));
                it.setSport(withSport ? sport : null);
            });
        }

        private CrowdStatusResponse statusFor(final List<CrowdReport> reports) {
            when(crowdReportRepository.findLatestReports(eq(VENUE_ID), isNull(), any())).thenReturn(
                reports
            );
            return crowdReportService.getCrowdStatus(VENUE_ID, null);
        }

        @Test
        @DisplayName("uses a single report's level directly")
        void singleReport() {
            final CrowdStatusResponse status = statusFor(List.of(report("BUSY", 0, false)));

            assertEquals("LIVE", status.getSource());
            assertEquals(1, status.getReportCount());
            assertEquals(3.0, status.getCrowdLevelScore(), 1e-9);
            assertEquals("BUSY", status.getCrowdLevel());
        }

        @Test
        @DisplayName("gives venue-wide reports half the weight of sport-specific reports")
        void venueWideReportsHaveHalfWeight() {
            // (0.5 * 0 + 1.0 * 3) / (0.5 + 1.0) = 2.0
            final CrowdStatusResponse status = statusFor(
                List.of(report("EMPTY", 0, false), report("BUSY", 0, true))
            );

            assertEquals(2.0, status.getCrowdLevelScore(), 1e-9);
            assertEquals("MODERATE", status.getCrowdLevel());
        }

        @Test
        @DisplayName("halves the weight of a report that is 60 minutes old")
        void olderReportsHaveLessWeight() {
            // (1.0 * 4 + 0.5 * 0) / (1.0 + 0.5) = 2.67
            final CrowdStatusResponse status = statusFor(
                List.of(report("PACKED", 0, true), report("EMPTY", 60, true))
            );

            assertEquals(8.0 / 3.0, status.getCrowdLevelScore(), 1e-9);
            assertEquals("BUSY", status.getCrowdLevel());
        }

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({
                // 1.4
                "'LIGHT,LIGHT,LIGHT,MODERATE,MODERATE', LIGHT",
                // 1.5 rounds up
                "'LIGHT,MODERATE', MODERATE",
                // 1.6
                "'LIGHT,LIGHT,MODERATE,MODERATE,MODERATE', MODERATE", })
        @DisplayName("rounds the score to the nearest level, rounding halves up")
        void roundsToNearestLevel(final String levels, final String expectedLevel) {
            final List<CrowdReport> reports = List.of(levels.split(",")).stream().map(
                level -> report(level, 0, true)
            ).toList();

            assertEquals(expectedLevel, statusFor(reports).getCrowdLevel());
        }

        @Test
        @DisplayName("reports the creation time of the newest report")
        void returnsLatestReportTime() {
            final CrowdReport newest = report("LIGHT", 5, true);
            final CrowdStatusResponse status = statusFor(
                List.of(report("BUSY", 30, true), newest, report("EMPTY", 90, true))
            );

            assertEquals(newest.getCreatedAt(), status.getLatestReportAt());
            assertEquals(3, status.getReportCount());
        }

        @Test
        @DisplayName("asks the repository for reports from the last 120 minutes")
        void usesTwoHourCutoff() {
            final Instant before = Instant.now().minus(120, ChronoUnit.MINUTES);
            statusFor(List.of());
            final Instant after = Instant.now().minus(120, ChronoUnit.MINUTES);

            final ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
            verify(crowdReportRepository).findLatestReports(
                eq(VENUE_ID),
                isNull(),
                cutoff.capture()
            );
            assertTrue(!cutoff.getValue().isBefore(before) && !cutoff.getValue().isAfter(after));
        }

        @Test
        @DisplayName("throws crowd.invalid_crowd_level_string for a stored report with a bad level")
        void rejectsInvalidStoredLevel() {
            final List<CrowdReport> reports = List.of(report("LOUD", 0, true));

            final CrowdException exception = assertThrows(
                CrowdException.class,
                () -> statusFor(reports)
            );

            assertEquals("crowd.invalid_crowd_level_string", exception.getCode());
        }
    }

    /**
     * Tests for {@link CrowdReportService#getCrowdLevelScore}.
     *
     * @author Emily Wang, Claude Code
     */
    @Nested
    @DisplayName("getCrowdLevelScore")
    class GetCrowdLevelScore {
        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({ "EMPTY, 0", "LIGHT, 1", "MODERATE, 2", "BUSY, 3", "PACKED, 4" })
        @DisplayName("maps each valid level to its score")
        void mapsValidLevels(final String level, final int expectedScore) {
            assertEquals(expectedScore, CrowdReportService.getCrowdLevelScore(level));
        }

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = { "busy", "", " ", "LOUD", " BUSY" })
        @NullSource
        @DisplayName("throws crowd.invalid_crowd_level_string for an invalid level")
        void rejectsInvalidLevels(final String level) {
            final CrowdException exception = assertThrows(
                CrowdException.class,
                () -> CrowdReportService.getCrowdLevelScore(level)
            );

            assertEquals("crowd.invalid_crowd_level_string", exception.getCode());
        }
    }
}
