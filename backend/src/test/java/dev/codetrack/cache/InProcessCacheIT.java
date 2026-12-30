package dev.codetrack.cache;

import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"codetrack.dataset.source-dir=target/fixture-dataset", "spring.cache.type=simple"})
class InProcessCacheIT extends CatalogCacheBase {}
