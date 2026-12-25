package com.example.exampleapi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
class ExampleApiIntegrationTest {

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("example")
            .withUsername("example")
            .withPassword("example");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @AfterAll
    static void stopPostgres() {
        POSTGRES.stop();
    }

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    CustomerController customerController;

    @Autowired
    CatalogController catalogController;

    @Autowired
    OrderController orderController;

    @Test
    void appliesAllMigrationsAndEndsWithTwentyApplicationTables() {
        Integer migrations = jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE success", Integer.class);
        assertEquals(42, migrations);

        List<String> tables = jdbc.queryForList("""
                SELECT table_name
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_type = 'BASE TABLE'
                  AND table_name <> 'flyway_schema_history'
                ORDER BY table_name
                """, String.class);

        Set<String> expected = Set.of(
                "categories", "customer_addresses", "customer_contacts", "customer_profiles",
                "customers", "order_items", "order_status_history", "orders", "payments",
                "product_prices", "product_tags", "product_variants", "products",
                "purchase_order_lines", "purchase_orders", "reviews", "stock_items",
                "suppliers", "tags", "warehouses");

        assertEquals(20, tables.size(), () -> "Unexpected tables: " + tables);
        assertEquals(expected, Set.copyOf(tables));
    }

    @Test
    void transformsAndPreservesSeedData() {
        assertEquals(5, count("SELECT count(*) FROM customers"));
        assertEquals(5, count("SELECT count(*) FROM customer_profiles"));
        assertEquals(7, count("SELECT count(*) FROM customer_addresses"));
        assertEquals(5, count("SELECT count(*) FROM customer_contacts"));
        assertEquals(1, count("""
                SELECT count(*)
                FROM customer_contacts cc
                JOIN customers c ON c.id = cc.customer_id
                WHERE c.email = 'alice@example.com' AND cc.contact_type = 'PHONE'
                """));
        assertEquals(5, count("SELECT count(*) FROM product_variants"));
        assertEquals(6, count("SELECT count(*) FROM product_prices"));
        assertEquals(6, count("SELECT count(*) FROM stock_items"));
        assertEquals(9, count("SELECT count(*) FROM order_status_history"));

        assertEquals(0, count("""
                SELECT count(*)
                FROM information_schema.columns
                WHERE table_schema = 'public'
                  AND table_name = 'customers'
                  AND column_name IN ('full_name', 'phone', 'address_line', 'city', 'postal_code', 'country')
                """));
        assertEquals(0, count("""
                SELECT count(*)
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name IN ('product_inventory', 'order_status_log', 'customer_contacts_legacy')
                """));
        assertEquals(0, count("""
                SELECT count(*)
                FROM information_schema.columns
                WHERE table_schema = 'public'
                  AND ((table_name = 'products' AND column_name IN ('price', 'currency'))
                       OR (table_name = 'order_items' AND column_name = 'product_id'))
                """));
    }

    @Test
    void servesReadEndpoints() {
        List<Map<String, Object>> customers = customerController.list();
        assertEquals(5, customers.size());

        long aliceId = ((Number) customers.get(0).get("id")).longValue();
        assertEquals(2, customerController.addresses(aliceId).size());
        assertEquals(2, customerController.contacts(aliceId).size());

        assertEquals(5, catalogController.products().size());
        assertEquals(6, catalogController.categoryTree().size());

        Map<String, Object> order = orderController.get("ORD-1001");
        assertEquals("PAID", order.get("status"));
        assertFalse(((List<?>) order.get("items")).isEmpty());
        assertFalse(((List<?>) order.get("status_history")).isEmpty());
    }

    @Test
    @Transactional
    void orderStatusUpdateWritesHistoryViaTrigger() {
        Map<String, Object> updated = orderController.updateStatus("ORD-1003", "PAID");
        assertEquals("PAID", updated.get("status"));

        assertEquals(1, count("""
                SELECT count(*)
                FROM order_status_history h
                JOIN orders o ON o.id = h.order_id
                WHERE o.order_number = 'ORD-1003' AND h.to_status = 'PAID'
                """));
    }

    private int count(String sql) {
        Integer result = jdbc.queryForObject(sql, Integer.class);
        assertTrue(result != null);
        return result;
    }
}
