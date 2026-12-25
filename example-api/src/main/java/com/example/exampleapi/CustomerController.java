package com.example.exampleapi;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/customers")
public class CustomerController {

    private final JdbcTemplate jdbc;

    public CustomerController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return jdbc.queryForList("""
                SELECT id, email, first_name, last_name, status, loyalty_points,
                       version, created_at::text AS created_at
                FROM customers
                WHERE deleted_at IS NULL
                ORDER BY id
                """);
    }

    @GetMapping("/{id}/addresses")
    public List<Map<String, Object>> addresses(@PathVariable long id) {
        return jdbc.queryForList("""
                SELECT id, address_type, line1, line2, city, postal_code, country, is_default
                FROM customer_addresses
                WHERE customer_id = ?
                ORDER BY address_type, id
                """, id);
    }

    @GetMapping("/{id}/contacts")
    public List<Map<String, Object>> contacts(@PathVariable long id) {
        return jdbc.queryForList("""
                SELECT id, contact_type, contact_value, is_primary,
                       verified_at::text AS verified_at
                FROM customer_contacts
                WHERE customer_id = ?
                ORDER BY contact_type, id
                """, id);
    }
}
