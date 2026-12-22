package vn.ticketbox;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.modulith.Modulithic;
import org.springframework.scheduling.annotation.EnableAsync;

@Modulithic
@EnableAsync
@SpringBootApplication
public class App {
    public static void main(String[] args) {
        if (args.length == 1 && "--migrate-only".equals(args[0])) {
            SchemaMigrations.main(new String[0]);
            return;
        }
        SpringApplication.run(App.class, args);
    }
}
