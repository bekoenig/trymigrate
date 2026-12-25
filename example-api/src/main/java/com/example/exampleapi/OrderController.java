package com.example.exampleapi;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private static final Set<String> ALLOWED_STATUSES =
            Set.of("NEW", "PAID", "SHIPPED", "CANCELLED", "REFUNDED");

    private final JdbcTemplate jdbc;

    public OrderController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/{orderNumber}")
    public Map<String, Object> get(@PathVariable String orderNumber) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT o.id, o.order_number, o.status::text AS status, o.currency,
                       o.subtotal, o.tax, o.total_amount, o.shipping_address,
                       o.placed_at::text AS placed_at, c.email AS customer_email
                FROM orders o
                JOIN customers c ON c.id = o.customer_id
                WHERE o.order_number = ?
                """, orderNumber);

        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found");
        }

        Map<String, Object> order = new LinkedHashMap<>(rows.get(0));
        long orderId = ((Number) order.get("id")).longValue();

        order.put("items", jdbc.queryForList("""
                SELECT oi.line_number, oi.quantity, oi.unit_price, oi.discount_amount, oi.line_total,
                       pv.sku AS variant_sku, p.name AS product_name
                FROM order_items oi
                JOIN product_variants pv ON pv.id = oi.product_variant_id
                JOIN products p ON p.id = pv.product_id
                WHERE oi.order_id = ?
                ORDER BY oi.line_number
                """, orderId));

        order.put("status_history", jdbc.queryForList("""
                SELECT from_status::text AS from_status, to_status::text AS to_status,
                       changed_at::text AS changed_at, changed_by
                FROM order_status_history
                WHERE order_id = ?
                ORDER BY changed_at, id
                """, orderId));

        return order;
    }

    @PostMapping("/{orderNumber}/status")
    @Transactional
    public Map<String, Object> updateStatus(@PathVariable String orderNumber,
                                            @RequestParam String status) {
        if (!ALLOWED_STATUSES.contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown order status");
        }

        int updated = jdbc.update("""
                UPDATE orders SET status = ?::order_status
                WHERE order_number = ?
                """, status, orderNumber);

        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found");
        }

        return get(orderNumber);
    }
}
