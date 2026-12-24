package it.unina.sidequest;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class SideQuestApplicationTests {

    @Test
    void contextLoads() {
    }
}