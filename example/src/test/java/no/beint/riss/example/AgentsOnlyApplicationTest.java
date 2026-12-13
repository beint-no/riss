package no.beint.riss.example;

import no.beint.riss.SpecSets;
import no.beint.riss.spring.RissController;
import no.beint.riss.validation.RissValidator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = "riss.openapi-enabled=false")
class AgentsOnlyApplicationTest {
    @Test
    void disablingOpenApiKeepsValidationAndAgentDiscovery(@Autowired ApplicationContext context) {
        assertTrue(context.getBeansOfType(RissController.class).isEmpty());
        assertNotNull(context.getBean(RissValidator.class));
        assertNotNull(SpecSets.required(null).agentsJson());
    }
}
