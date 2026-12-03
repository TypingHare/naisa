package com.naisa.test.seed;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import jakarta.annotation.Priority;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import com.naisa.model.entity.Sport;
import com.naisa.model.entity.Venue;
import com.naisa.model.entity.VenueSport;
import com.naisa.repository.SportRepository;
import com.naisa.repository.VenueRepository;
import com.naisa.repository.VenueSportRepository;
import com.naisa.util.Beans;

import net.datafaker.Faker;

/**
 * Represents a venue sport database seeder, run after venues and sports are inserted.
 *
 * @author Vincent Lai, Codex
 */
@Component
@Priority(400)
public final class VenueSportDatabaseSeeder extends DatabaseSeeder<VenueSport> {
    private static final Logger LOGGER = LoggerFactory.getLogger(VenueSportDatabaseSeeder.class);
    private static final int COMPARISON_GROUP_SIZE = 5;

    private final VenueRepository venueRepository;
    private final SportRepository sportRepository;
    private final VenueSportRepository venueSportRepository;

    public VenueSportDatabaseSeeder(
        final VenueRepository venueRepository,
        final SportRepository sportRepository,
        final VenueSportRepository venueSportRepository
    ) {
        super();
        this.venueRepository = venueRepository;
        this.sportRepository = sportRepository;
        this.venueSportRepository = venueSportRepository;
    }

    /**
     * Generates distinct venue-sport pairs with prices and facility attributes.
     *
     * <p>
     * In each group of five sports, the first is offered at up to five consecutive venues so they
     * can be compared. The other sports start at their corresponding venues, giving those venues a
     * second sport. Later passes continue each sport's rotation through the remaining venues.
     *
     * @param seed  the seed to use for random data generation
     * @param count the number of venue sports to generate
     * @return the generated venue sports
     * @throws IllegalArgumentException if the count exceeds the available distinct pairs
     * @author Vincent Lai, Codex
     */
    @Override
    public List<VenueSport> generateEntities(final long seed, final int count) {
        final List<Venue> venues = venueRepository.findAll(Sort.by("id"));
        final List<Sport> sports = sportRepository.findAll(Sort.by("id"));
        if (count > (long) venues.size() * sports.size()) {
            throw new IllegalArgumentException("Not enough distinct venue-sport pairs to seed.");
        }
        final Faker faker = getFaker(seed);
        // Reserve a row for a second sport when a small batch can demonstrate both relationships.
        final int comparisonSize = Math.clamp((long) count - 1, 2, COMPARISON_GROUP_SIZE);

        final List<VenueSport> venueSports = new ArrayList<>();
        for (int pass = 0; venueSports.size() < count; pass++) {
            for (int sport = 0; sport < sports.size(); sport++) {
                final int venuesPerPass = sport % COMPARISON_GROUP_SIZE == 0 ? comparisonSize : 1;
                final int start = pass * venuesPerPass;
                final int end = Math.min(start + venuesPerPass, venues.size());
                for (int offset = start; offset < end; offset++) {
                    final Venue venue = venues.get((sport + offset) % venues.size());
                    venueSports.add(createVenueSport(venue, sports.get(sport), faker));
                    if (venueSports.size() == count) {
                        return venueSports;
                    }
                }
            }
        }

        return venueSports;
    }

    /**
     * Creates the seeded offering for one venue and sport.
     *
     * @param venue the venue offering the sport
     * @param sport the sport offered
     * @param faker the generator for facility attributes
     * @return the venue sport
     * @author Vincent Lai, Codex
     */
    private static VenueSport createVenueSport(
        final Venue venue,
        final Sport sport,
        final Faker faker
    ) {
        return Beans.create(VenueSport.class, it -> {
            it.setVenue(venue);
            it.setSport(sport);
            it.setPrice(BigDecimal.valueOf(faker.number().numberBetween(0, 10_001), 2));
            it.setIsIndoor(faker.bool().bool());
            it.setHasLighting(faker.bool().bool());
        });
    }

    /**
     * Inserts the generated venue sports into the database and logs the insertion.
     *
     * @param entities the venue sports to insert
     * @author Vincent Lai, Codex
     */
    @Override
    public void seed(final List<VenueSport> entities) {
        venueSportRepository.saveAll(entities);
        LOGGER.info("Inserted {} seed venue sports into the database.", entities.size());
    }
}
