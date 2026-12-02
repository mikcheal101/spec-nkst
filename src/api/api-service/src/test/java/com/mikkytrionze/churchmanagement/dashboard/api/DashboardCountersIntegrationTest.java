package com.mikkytrionze.churchmanagement.dashboard.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.dashboard.api.response.DashboardResponse;
import com.mikkytrionze.churchmanagement.dashboard.application.service.DashboardServiceImpl;
import com.mikkytrionze.churchmanagement.dashboard.infrastructure.AnnouncementClient;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.search.support.SearchIntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.mockito.Mockito.when;

/** T077 - dashboard counts against real MySQL with the announcement provider stubbed. */
@SpringBootTest(properties = {
        "spring.jpa.show-sql=false",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
class DashboardCountersIntegrationTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        SearchIntegrationTestSupport.registerProperties(registry);
    }

    @Autowired private DashboardServiceImpl dashboardService;
    @Autowired private ChurchRepository churchRepository;
    @Autowired private MemberRepository memberRepository;

    @MockitoBean private AnnouncementClient announcementClient;

    @BeforeEach
    void seed() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin", "n/a",
                        AuthorityUtils.createAuthorityList("ROLE_SUPER_ADMIN")));
        memberRepository.deleteAll();
        churchRepository.deleteAll();
        Church church = churchRepository.save(Church.builder()
                .name("DASHBOARD CHURCH").address("1 Dashboard Way")
                .status("ACTIVE").churchType("PARENT").build());
        memberRepository.save(Member.builder()
                .tel("dash-1").firstName("Ada").lastName("Okafor").gender(Gender.FEMALE)
                .church(church).build());
        when(announcementClient.count()).thenReturn(
                com.mikkytrionze.churchmanagement.dashboard.api.response.CounterAvailability.available(4));
    }

    @Test
    void returnsLiveScopedCountsAndAvailability() {
        DashboardResponse response = dashboardService.getCounters();

        assertThat(response.getChurches()).isEqualTo(1);
        assertThat(response.getMembers()).isEqualTo(1);
        assertThat(response.getAnnouncements()).isEqualTo(4);
        assertThat(response.getAvailability().get("churches").status())
                .isEqualTo(com.mikkytrionze.churchmanagement.dashboard.api.response.CounterAvailabilityStatus.AVAILABLE);
        assertThat(response.getAvailability().get("contributions").reason())
                .isEqualTo(com.mikkytrionze.churchmanagement.dashboard.api.response.CounterUnavailableReason.NO_PROVIDER_CONFIGURED);
    }
}
