package org.sky.service.billing;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sky.service.exception.DuplicateSubscriptionException;
import org.sky.service.exception.InsufficientFundsException;
import org.sky.service.exception.InvalidEmailException;
import org.sky.service.exception.InvalidSubscriptionException;
import org.sky.service.exception.PromoCodeExpiredException;
import org.sky.service.exception.SubscriptionNotFoundException;
import org.sky.service.model.CloudSync;
import org.sky.service.model.CorporateSubscription;
import org.sky.service.model.PromoCode;
import org.sky.service.model.SoftwareLicense;
import org.sky.service.model.UserSubscription;
import org.sky.service.repository.SubscriptionRepository;
import org.sky.service.service.impl.EmailNotification;
import org.sky.service.service.impl.SmsNotification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LicenseServerTest {

    private static final String TEST_JDBC_URL = "jdbc:h2:mem:server_testdb_4_2;DB_CLOSE_DELAY=-1";
    private static SubscriptionRepository repository;
    private LicenseServer server;

    @BeforeAll
    static void initDb() {
        repository = new SubscriptionRepository(TEST_JDBC_URL);
        repository.initDatabase();
    }

    @BeforeEach
    void setUp() {
        repository.clearAll();
        server = new LicenseServer(repository, new EmailNotification(), new SmsNotification());
    }

    @Test
    void calculateBillingPrice_withTierOptionsAndPromo_returnsExpectedTotal() throws PromoCodeExpiredException {
        // Arrange
        UserSubscription sub = new UserSubscription("CodePulse IDE", 500.0, "Business"); // 900
        sub.addOption(new CloudSync("Git Sync", 100.0));                                 // 1000
        sub.addOption(new CloudSync("Auto Backup", 200.0));                              // 1200
        sub.applyPromo(PromoCode.builder()
                .code("SAVE10")
                .discountPercent(10)                                                     // 1080
                .expirationDate(LocalDate.now().plusDays(30))
                .build());

        // Act
        double actualPrice = sub.calculateBillingPrice();

        // Assert
        assertEquals(1080.0, actualPrice, 0.01);
    }

    @Test
    void createSubscription_withNegativePrice_throwsInvalidSubscriptionException() {
        assertThrows(InvalidSubscriptionException.class,
                () -> new UserSubscription("BrokenApp", -100.0, "Individual"));
    }

    @Test
    void processPaymentByEmail_unknownEmail_throwsSubscriptionNotFoundException() {
        assertThrows(SubscriptionNotFoundException.class,
                () -> server.processPaymentByEmail("missing@example.com"));
    }

    @Test
    void registerSubscription_invalidEmail_doesNotInsertIntoDatabase() {
        UserSubscription sub = new UserSubscription("ValidApp", 500.0, "Individual");
        assertThrows(InvalidEmailException.class,
                () -> server.registerSubscription("wrong-email", "+79991112233", sub, 1000.0));
        assertEquals(0, server.getDatabaseSize());
    }

    @Test
    void findVipClientsAndTotalRevenue_readsFromDatabase() throws DuplicateSubscriptionException {
        // Arrange
        server.registerSubscription("cheap@test.com", "+79001111111",
                new UserSubscription("Basic", 300.0, "Individual"), 5000.0);              // 300
        server.registerSubscription("mid@test.com", "+79002222222",
                new UserSubscription("Mid", 1000.0, "Business"), 5000.0);                 // 1800
        server.registerSubscription("vip@test.com", "+79003333333",
                new CorporateSubscription("Corp", 1000.0, "Enterprise", 2), 10000.0);     // 6000

        // Act
        List<SoftwareLicense> vipClients = server.findVipClients(1500.0);
        double totalRevenue = server.calculateTotalRevenue();

        // Assert
        assertEquals(2, vipClients.size());
        assertEquals(8100.0, totalRevenue, 0.01);
    }

    @Test
    void processPaymentByEmail_marksPaidDeductsBalanceAndChecksFunds() throws Exception {
        // Arrange
        server.registerSubscription("payer@test.com", "+79005556677",
                new UserSubscription("Pro", 1000.0, "Individual"), 1200.0);

        // Act
        double paidAmount = server.processPaymentByEmail("payer@test.com");

        // Assert
        assertEquals(1000.0, paidAmount, 0.01);
        assertTrue(server.getAllSubscriptions().get(0).isPaid());
        assertEquals(200.0, repository.findBalanceByEmail("payer@test.com").orElse(-1.0), 0.01);
        assertThrows(InsufficientFundsException.class,
                () -> server.processPaymentByEmail("payer@test.com"));
    }
}
