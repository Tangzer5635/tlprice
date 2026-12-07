package fr.tlprice;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Rejoue toutes les migrations Flyway sur un vrai PostgreSQL, puis laisse
 * Hibernate verifier (ddl-auto=validate) que chaque entite correspond au
 * schema obtenu. Si une entite change sans migration, ce test echoue en CI
 * — et non en production.
 *
 * Lance seulement si TLPRICE_TEST_PG_URL est defini (job CI avec un service
 * PostgreSQL) : en local, les tests utilisent H2.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "TLPRICE_TEST_PG_URL", matches = ".+")
@TestPropertySource(properties = {
    "spring.datasource.url=${TLPRICE_TEST_PG_URL}",
    "spring.datasource.username=${TLPRICE_TEST_PG_USER:tlprice}",
    "spring.datasource.password=${TLPRICE_TEST_PG_PASSWORD:tlprice}",
    "spring.datasource.driver-class-name=org.postgresql.Driver",
    "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect",
    "spring.flyway.enabled=true",
    "spring.jpa.hibernate.ddl-auto=validate",
    "tlprice.cle-chiffrement=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
})
class MigrationsPostgresTest {

    @Autowired
    Flyway flyway;

    @Test
    void migrationsAppliqueesEtEntitesConformes() {
        // Le contexte n a pu demarrer que si Hibernate a valide le schema.
        assertThat(flyway.info().pending()).isEmpty();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("6");
    }
}
