package at.v3rtumnus.planman.conf;

import at.v3rtumnus.planman.controller.ui.UiController;
import at.v3rtumnus.planman.service.BalanceService;
import at.v3rtumnus.planman.service.CreditService;
import at.v3rtumnus.planman.service.ExpenseService;
import at.v3rtumnus.planman.service.FinanceService;
import at.v3rtumnus.planman.service.InsuranceService;
import at.v3rtumnus.planman.service.PlanManAccessDeniedHandler;
import at.v3rtumnus.planman.service.PlanManUserDetailsService;
import at.v3rtumnus.planman.service.ThymeleafService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import javax.sql.DataSource;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Static files are cacheable (Spring Security's no-store must not win) and linked by content hash.
 * Runs the real SecurityConfig with Boot's filter order, as in production: the Boot 4 slice loads no
 * security on its own, and ResourceUrlEncodingFilter only works inside Spring Security's chain
 * (DisableEncodeUrlFilter stops encodeURL for filters outside it).
 */
@WebMvcTest(UiController.class)
@Import({SecurityConfig.class, PlanManAccessDeniedHandler.class})
@ImportAutoConfiguration({SecurityAutoConfiguration.class, ServletWebSecurityAutoConfiguration.class,
        SecurityFilterAutoConfiguration.class})
class StaticResourceCachingTest {

    private static final Pattern VERSIONED_BOOTSTRAP =
            Pattern.compile("/resources/vendor/bootstrap/css/bootstrap\\.min-[0-9a-f]{32}\\.css");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PlanManUserDetailsService userDetailsService;
    @MockitoBean
    private DataSource dataSource;
    @MockitoBean
    private CacheManager cacheManager;
    @MockitoBean
    private FinanceService financeService;
    @MockitoBean
    private BalanceService balanceService;
    @MockitoBean
    private CreditService creditService;
    @MockitoBean
    private InsuranceService insuranceService;
    @MockitoBean
    private ExpenseService expenseService;

    @TestConfiguration
    static class Config {
        @Bean
        ThymeleafService thymeleafService() {
            return Mockito.mock(ThymeleafService.class);
        }
    }

    @Test
    void staticFile_isCachedForAYear() throws Exception {
        mockMvc.perform(get("/resources/vendor/bootstrap/css/bootstrap.min.css"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=31536000, public"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().doesNotExist("Pragma"))
                .andExpect(header().doesNotExist("Expires"));
    }

    @Test
    @WithMockUser // UiController's @ModelAttribute reads the logged-in user
    void pageLinks_carryContentHash_andVersionedUrlIsServed() throws Exception {
        String html = mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        Matcher m = VERSIONED_BOOTSTRAP.matcher(html);
        assertThat(m.find()).as("versioned bootstrap link in /login").isTrue();

        mockMvc.perform(get(m.group()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=31536000, public"));
    }

    @Test
    @WithMockUser // UiController's @ModelAttribute reads the logged-in user
    void pages_stayUncached() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    void cssFontUrls_areVersioned() throws Exception {
        mockMvc.perform(get("/resources/vendor/bootstrap-icons/bootstrap-icons.css"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("fonts/bootstrap-icons-")))
                .andExpect(content().string(not(containsString("url(\"./fonts/bootstrap-icons.woff2"))));
    }
}
