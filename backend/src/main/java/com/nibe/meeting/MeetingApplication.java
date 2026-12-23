package com.nibe.meeting;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class MeetingApplication {

    public static void main(String[] args) {
        // Always work in UTC. The PostgreSQL driver sends the JVM time zone to the server, and the server
        // rejects old names that Windows still reports, such as Asia/Calcutta.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(MeetingApplication.class, args);
    }
}
