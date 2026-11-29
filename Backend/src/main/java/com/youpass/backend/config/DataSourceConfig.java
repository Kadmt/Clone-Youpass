package com.youpass.backend.config;


import com.zaxxer.hikari.HikariDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import javax.sql.DataSource;

@Configuration
public class DataSourceConfig {

    @Bean
    public DataSource dataSource(org.springframework.core.env.Environment environment) {
        HikariDataSource dataSource = new HikariDataSource();

        String dbUrl = environment.getProperty("spring.datasource.url");
        dataSource.setJdbcUrl( org.springframework.util.StringUtils.hasText(dbUrl) ? dbUrl : "jdbc:postgresql://localhost:5432/CloneYoupass");
        // chống bị crash app khi bị biến môi trường null, tạo một fallback cho biến môi trường

        String dbUsername = environment.getProperty("spring.datasource.username");
        dataSource.setUsername( org.springframework.util.StringUtils.hasText(dbUsername) ? dbUsername : "postgres");

        String dbPassword = environment.getProperty("spring.datasource.password");
        dataSource.setPassword(org.springframework.util.StringUtils.hasText(dbPassword) ? dbPassword : "03062006");

        dataSource.setMaximumPoolSize(15);
        dataSource.setMinimumIdle(5);
        dataSource.setConnectionTimeout(30000);
        dataSource.setIdleTimeout(600000);
        dataSource.setMaxLifetime(1800000);

        return dataSource;
    }
}
