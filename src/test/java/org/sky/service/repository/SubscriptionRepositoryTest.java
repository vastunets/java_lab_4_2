package org.sky.service.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sky.service.exception.PromoCodeExpiredException;
import org.sky.service.model.CloudSync;
import org.sky.service.model.CorporateSubscription;
import org.sky.service.model.PromoCode;
import org.sky.service.model.SoftwareLicense;
import org.sky.service.model.UserSubscription;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubscriptionRepositoryTest {

    private static final String TEST_JDBC_URL = "jdbc:h2:mem:testdb_4_2;DB_CLOSE_DELAY=-1";
    private static SubscriptionRepository repository;

    @BeforeAll
    static void initDb() {
        repository = new SubscriptionRepository(TEST_JDBC_URL);
        repository.initDatabase();
    }

    @BeforeEach
    void cleanDb() {
        repository.clearAll();
    }

    @Test
    void saveAndFindByEmail_userSubscriptionWithTwoOptionsAndPromo_restoresIdenticalPrice()
            throws PromoCodeExpiredException {
        // Arrange
        String email = "alice@example.com";
        String phone = "+79112223344";
        UserSubscription original = new UserSubscription("CodePulse IDE", 500.0, "Business");
        original.addOption(new CloudSync("Git Sync", 100.0));
        original.addOption(new CloudSync("Auto Backup", 200.0));
        original.applyPromo(PromoCode.builder()
                .code("SAVE10")
                .discountPercent(10)
                .expirationDate(LocalDate.now().plusDays(30))
                .build());

        double expectedPrice = original.calculateBillingPrice();

        // Act
        repository.save(email, phone, original, 5000.0);
        Optional<SoftwareLicense> loadedOpt = repository.findByEmail(email);

        // Assert
        assertTrue(loadedOpt.isPresent());
        SoftwareLicense loaded = loadedOpt.get();
        assertInstanceOf(UserSubscription.class, loaded);
        assertEquals(email, loaded.getEmail());
        assertEquals(phone, loaded.getPhone());
        assertFalse(loaded.isPaid());
        assertEquals(2, loaded.getAppliedOptions().size());
        assertEquals(expectedPrice, loaded.calculateBillingPrice(), 0.01);
    }

    @Test
    void markPaidAndUpdateBalance_persistsPaidFlagAndNewBalance() {
        // Arrange
        UserSubscription sub = new UserSubscription("Editor", 500.0, "Individual");
        repository.save("bob@test.com", "+79007778899", sub, 1500.0);

        // Act
        repository.markPaidAndUpdateBalance("bob@test.com", 1000.0);
        SoftwareLicense loaded = repository.findByEmail("bob@test.com").orElseThrow();
        double balance = repository.findBalanceByEmail("bob@test.com").orElse(-1.0);

        // Assert
        assertTrue(loaded.isPaid());
        assertEquals(1000.0, balance, 0.01);
    }

    @Test
    void findAll_returnsAllSavedSubscriptions() {
        // Arrange
        UserSubscription s1 = new UserSubscription("App1", 400.0, "Individual");
        s1.addOption(new CloudSync("Opt1", 50.0));
        CorporateSubscription s2 = new CorporateSubscription("App2", 800.0, "Business", 2);
        s2.addOption(new CloudSync("Opt2", 100.0));

        repository.save("u1@test.com", "+79001112233", s1, 1000.0);
        repository.save("u2@test.com", "+79004445566", s2, 5000.0);

        // Act
        List<SoftwareLicense> all = repository.findAll();

        // Assert
        assertEquals(2, all.size());
    }
}
