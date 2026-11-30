## Resumen

<!-- Describe brevemente qué implementa o corrige este PR y el número de ticket -->

## Dominios afectados

- [ ] `shared`
- [ ] `identity`
- [ ] `lender`
- [ ] `loan`
- [ ] `ledger`
- [ ] `payment`
- [ ] `delinquency`
- [ ] `creditprofile`
- [ ] `portfolio`

## Checklist técnico (antes de Code Review)

- [ ] `mvn verify` pasa localmente (tests unitarios, Spring Modulith/ArchUnit, integridad de grafo y Testcontainers)
- [ ] Todos los montos usan `BigDecimal` / `NUMERIC(18,4)` (sin `float`/`double`) y las fechas de vencimiento usan `LocalDate` / `DATE`
- [ ] Si agrega migraciones Flyway, son nuevas e inmutables (sin modificar migraciones previas)
- [ ] Nodos correspondientes en `docs/domain-graph/` actualizados (endpoints, invariantes, conexiones, fixes/mejoras)
