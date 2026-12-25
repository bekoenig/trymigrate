package com.example.exampleapi;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class CatalogController {

    private final JdbcTemplate jdbc;

    public CatalogController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/products")
    public List<Map<String, Object>> products() {
        return jdbc.queryForList("""
                SELECT p.id, p.sku, p.name, p.active,
                       cpp.variant_id, cpp.variant_sku, cpp.amount, cpp.currency,
                       p.attributes::text AS attributes
                FROM products p
                LEFT JOIN v_current_product_prices cpp ON cpp.product_id = p.id
                ORDER BY p.id, cpp.variant_id
                """);
    }

    @GetMapping("/categories/tree")
    public List<Map<String, Object>> categoryTree() {
        return jdbc.queryForList("""
                SELECT id, parent_id, name, slug, depth, path
                FROM v_category_tree
                ORDER BY path
                """);
    }
}
