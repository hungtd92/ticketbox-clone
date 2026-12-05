package vn.ticketbox;

import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.modulith.events.core.DefaultEventPublicationRegistry;
import org.springframework.modulith.events.core.EventPublicationRepository;
import org.springframework.modulith.events.core.PublicationTargetIdentifier;
import org.springframework.modulith.events.core.TargetEventPublication;
import vn.ticketbox.auth.OtpRequested;

@Configuration(proxyBeanMethods = false)
class EventPublicationConfig {
    @Bean
    @Primary
    DefaultEventPublicationRegistry otpExcludingPublicationRegistry(
            EventPublicationRepository repository) {
        return new DefaultEventPublicationRegistry(repository, Clock.systemUTC()) {
            // OTP delivery is transient. Never store the OTP or recipient in the registry.
            @Override
            public Collection<TargetEventPublication> store(
                    Object event, Stream<PublicationTargetIdentifier> targets) {
                return event instanceof OtpRequested ? List.of() : super.store(event, targets);
            }

            @Override
            public void markCompleted(Object event, PublicationTargetIdentifier target) {
                if (!(event instanceof OtpRequested)) {
                    super.markCompleted(event, target);
                }
            }

            @Override
            public void markFailed(Object event, PublicationTargetIdentifier target) {
                if (!(event instanceof OtpRequested)) {
                    super.markFailed(event, target);
                }
            }
        };
    }
}
