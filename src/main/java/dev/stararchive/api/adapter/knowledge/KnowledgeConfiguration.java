package dev.stararchive.api.adapter.knowledge;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.stararchive.api.application.port.KnowledgeReleasePort;
import java.nio.file.Path;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;

@Configuration(proxyBeanMethods = false)
class KnowledgeConfiguration {
    @Bean
    @Profile("!mysql")
    KnowledgeReleasePort emptyKnowledgeRelease() {
        return Optional::empty;
    }

    @Bean
    @Profile("mysql")
    KnowledgeReleasePort mysqlKnowledgeRelease(JdbcClient jdbc, ObjectMapper mapper,
            @Value("${stararchive.knowledge.active-version:}") String activeVersion,
            @Value("${stararchive.knowledge.release-directory:}") String directory) {
        return new JdbcKnowledgeRelease(jdbc, mapper, activeVersion, directory.isBlank() ? null : Path.of(directory));
    }
}
