package vn.medipass.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class MediPassBackendApplication {
    public static void main(String[] args) {
        SpringApplication.run(MediPassBackendApplication.class, args);
    }
}
