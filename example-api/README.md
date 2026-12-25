# example-api

Minimales Spring-Boot-Beispiel (Spring Boot 4.2, Java 17, Flyway, PostgreSQL) mit einem
umfangreichen relationalen Datenmodell. Das Verzeichnis ist ein eigenständiges
Maven-Projekt: Es hat eine eigene Parent-POM und ist **kein Modul** des
`trymigrate`-Builds.

## Schnellstart

```bash
cd example-api
docker compose up -d postgres
mvn spring-boot:run
```

Die Flyway-Migrationen (`src/main/resources/db/migration`) werden beim Start
automatisch ausgeführt.

```bash
curl http://localhost:8080/api/customers
curl http://localhost:8080/api/customers/1/addresses
curl http://localhost:8080/api/customers/1/contacts
curl http://localhost:8080/api/products
curl http://localhost:8080/api/categories/tree
curl http://localhost:8080/api/orders/ORD-1001
curl -X POST 'http://localhost:8080/api/orders/ORD-1003/status?status=PAID'
```

Integrationstest inkl. PostgreSQL-Testcontainer:

```bash
cd example-api
mvn test
```

Der Test prüft unter anderem, dass alle 42 Migrationen laufen und das Zielschema
aus genau 20 Anwendungstabellen besteht.

## Migrationsqualität mit trymigrate

`ExampleApiMigrationQualityTest` validiert die Migrationen zusätzlich mit
`trymigrate`. Der Test migriert bis `latest` und prüft das Schema über den
injizierten `Catalog`-Parameter.

Die Qualitätsprüfung ist über `@TrymigrateVerifyLints(failOn = LintSeverity.medium)`
aktiviert und umfasst auch die SQL-Skript-/Statement-Lints von `trymigrate`.
Akzeptierte Katalog- und Skript-Lints stehen versionsbezogen in
`src/test/resources/trymigrate/example-api.suppressions.yml` und werden über
`@TrymigrateSuppressAll` angewendet.

Neue Lints lassen den Test fehlschlagen. Zum Neugenerieren der Allowlist die
Datei löschen und den Test ausführen; der generierte Entwurf liegt unter
`target/trymigrate-suppress-all/trymigrate/example-api.suppressions.yml` und muss
nach Review zurück nach `src/test/resources/trymigrate/` kopiert werden.
Lint-Reports und SchemaCrawler-Scribe-Dokumentation entstehen unter
`target/trymigrate-lint-reports/` bzw. `target/trymigrate-scribe/`.

Da `trymigrate` hier als lokale `2.0.0-SNAPSHOT` referenziert wird, muss vor dem
ersten Testlauf im Repository-Wurzelverzeichnis `mvn install -DskipTests` gelaufen
sein.

## Zieldatenmodell (20 Tabellen)

`categories`, `customer_addresses`, `customer_contacts`, `customer_profiles`,
`customers`, `order_items`, `order_status_history`, `orders`, `payments`,
`product_prices`, `product_tags`, `product_variants`, `products`,
`purchase_order_lines`, `purchase_orders`, `reviews`, `stock_items`, `suppliers`,
`tags`, `warehouses`.

Zusätzlich existieren drei lesende Views (`v_current_product_prices`,
`v_category_tree`, `v_order_overview`), die nicht als Anwendungstabellen zählen.
`flyway_schema_history` wird ebenfalls nicht mitgezählt.

## Migrationsverlauf (42 Skripte)

| Version | Skript | Konzept / Technik |
|---|---|---|
| V1 | `initial_schema` | Größeres initiales Schema mit 13 Tabellen, Constraints, Indizes, JSONB, FKs |
| V2 | `seed_demo_data` | Beispieldaten inkl. absichtlich „unsauberer" Werte für spätere Transformationen |
| V3 | `customers_add_split_name_columns` | Expand: neue Spalten + Trigger für Dual-Write/Kompatibilität |
| V4 | `customers_backfill_split_name` | Backfill bestehender Daten |
| V5 | `customers_contract_full_name` | Contract: `NOT NULL`, Trigger/Funktion und alte Spalte entfernen |
| V6 | `customer_profiles` | 1:1-Beziehung über Shared Primary Key, JSONB-Präferenzen |
| V7 | `customer_contacts_new` | Neue Tabelle, Normalisierung/Deduplizierung, Partial Unique Index, Mirror-Trigger |
| V8 | `customer_contacts_swap` | Online-Tabellenwechsel (Rename/Swap), alte Tabelle löschen |
| V9 | `customer_addresses` | Adressen aus `customers` in 1:N-Tabelle auslagern, Default-Adresse per Partial Unique Index |
| V10 | `customers_drop_legacy_columns` | Contract: alte Adress-/Telefon-Spalten entfernen |
| V11 | `updated_at_triggers` | Zentrale Trigger-Funktion für `updated_at` |
| V12 | `customers_soft_delete_and_version` | Soft Delete, Optimistic Locking (`version`), Check-Constraint |
| V13 | `customers_unique_email_concurrently` | Partial Unique Index, case-insensitive, `CREATE INDEX CONCURRENTLY` (non-transactional) |
| V14 | `tags_and_product_tags` | Many-to-Many über Assoziationstabelle mit Composite PK und Metadaten |
| V15 | `product_variants` | 1:N-Varianten, Default-Variante per Partial Unique Index, Backfill |
| V16 | `product_prices_temporal` | Temporale Preise, Domain, `daterange`, Exclusion Constraint (`btree_gist`) |
| V17 | `products_drop_legacy_price` | Contract: Preis-/Währungsspalten aus `products` entfernen |
| V18 | `warehouses_and_stock_items` | Normalisierung von Lagerbeständen, Composite PK, Cross-Column-Check, Mirror-Trigger |
| V19 | `drop_product_inventory` | Alte Tabelle nach Datentransformation löschen |
| V20 | `order_items_add_variant` | Expand: neue Varianten-Referenz + Backfill über Default-Variante |
| V21 | `order_items_variant_fk_not_valid` | Fremdschlüssel als `NOT VALID` ohne langen Table-Scan |
| V22 | `order_items_validate_variant_fk` | `VALIDATE CONSTRAINT` separat |
| V23 | `order_items_variant_index_concurrently` | Index auf neuem FK parallel aufbauen |
| V24 | `order_items_contract_product` | Contract: `NOT NULL`, alte FK-/Produktspalte entfernen |
| V25 | `order_items_line_numbers` | Zeilennummern per Window Function, Composite Unique |
| V26 | `order_items_generated_line_total` | Generated Stored Column + Cross-Column Check |
| V27 | `orders_generated_total` | Generierter Gesamtbetrag |
| V28 | `orders_status_enum_expand` | Enum-Typ einführen, parallele Spalte anlegen |
| V29 | `orders_status_enum_backfill` | Backfill per Cast |
| V30 | `orders_status_enum_contract` | Contract: Enum-Spalte aktivieren, Text-Spalte entfernen |
| V31 | `order_status_enum_add_value` | Enum-Erweiterung in eigener Migration |
| V32 | `order_status_history` | Neue History-Tabelle, Backfill mit `lag()`, Trigger auf Statusänderungen |
| V33 | `drop_order_status_log` | Alte Log-Tabelle nach Transformation löschen |
| V34 | `categories_constraints` | `UNIQUE NULLS NOT DISTINCT`, Sortierspalte, Check-Constraints |
| V35 | `payments_idempotency_key` | Expand + Backfill für Idempotency-Key |
| V36 | `payments_idempotency_unique_concurrently` | Partial Unique Index concurrently |
| V37 | `reviews_rating_check_not_valid` | Check-Constraint als `NOT VALID` |
| V38 | `reviews_validate_and_extend` | `VALIDATE CONSTRAINT`, additive Spalten |
| V39 | `reviews_unique_concurrently` | Eindeutigkeit pro Kunde/Produkt concurrently |
| V40 | `purchase_order_lines_line_numbers` | Backfill mit Window Function, Composite Unique |
| V41 | `purchase_order_lines_generated_total` | Generated Stored Column |
| V42 | `views_and_comments` | Views (u. a. rekursiver Kategoriebaum), Tabellenkommentare |

## Zero-Downtime-Muster im Beispiel

- **Expand → Backfill → Contract** für Namensaufteilung, Preise, Varianten, Enum-Umstellung und Textspalten.
- **Dual-Write/Mirror-Trigger**, damit alte Tabellen während der Umstellung weiter funktionieren.
- **Tabellen-Transformation mit anschließendem Drop**:
  `customer_contacts` → neue Tabelle, `product_inventory` → `warehouses`/`stock_items`,
  `order_status_log` → `order_status_history`.
- **`NOT VALID` + `VALIDATE CONSTRAINT`** für FKs und Checks.
- **`CREATE INDEX CONCURRENTLY`** in eigenen, nicht-transaktionalen Migrationen.
  Dafür ist in `application.yml` `spring.flyway.postgresql.transactional-lock: false`
  gesetzt; sonst hält Flyways eigener transaktionaler Advisory-Lock eine offene
  Transaktion und `CREATE INDEX CONCURRENTLY` würde warten.

## Weitere relationale Konzepte

Surrogat- und natürliche Schlüssel, Composite Primary Keys, Composite Unique,
partielle und funktionale Indizes, GIN auf JSONB, Self-Referencing FK
(Kategorien), 1:1 / 1:N / N:M, `ON DELETE CASCADE`/`RESTRICT`/`SET NULL`,
Check-Constraints, Generated Columns, Domains, Enums, Temporal Tables mit
Exclusion Constraint, Soft Delete, Optimistic Locking und automatisierte
History per Trigger.
