package vn.ticketbox.mockpayment;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import vn.ticketbox.platform.crypto.MockPaymentSignature;

@SpringBootTest(properties = "MOCK_PAYMENT_SECRET=mock-test-only")
@AutoConfigureMockMvc
class MockCheckoutTest {
    @Autowired private MockMvc mvc;

    @Test
    void rejectsTamperedAmountAndExpiredLink() throws Exception {
        var id = UUID.randomUUID();
        String url = "http://localhost:3000/";
        long exp = Instant.now().plusSeconds(60).getEpochSecond();
        var signer = new MockPaymentSignature("mock-test-only");
        String sig = signer.sign(MockPaymentSignature.checkout(id, 50000, url, exp), new byte[0]);
        mvc.perform(
                        get("/pay/{id}", id)
                                .param("amount", "50000")
                                .param("returnUrl", url)
                                .param("exp", Long.toString(exp))
                                .param("sig", sig))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Thanh toán thành công")));
        mvc.perform(
                        get("/pay/{id}", id)
                                .param("amount", "1")
                                .param("returnUrl", url)
                                .param("exp", Long.toString(exp))
                                .param("sig", sig))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(not(containsString("<form"))));
        mvc.perform(
                        post("/pay/{id}", id)
                                .param("amount", "1")
                                .param("returnUrl", url)
                                .param("exp", Long.toString(exp))
                                .param("sig", sig)
                                .param("action", "success"))
                .andExpect(status().isBadRequest());
        long past = exp - 120;
        String expired =
                signer.sign(MockPaymentSignature.checkout(id, 50000, url, past), new byte[0]);
        mvc.perform(
                        get("/pay/{id}", id)
                                .param("amount", "50000")
                                .param("returnUrl", url)
                                .param("exp", Long.toString(past))
                                .param("sig", expired))
                .andExpect(status().isBadRequest());
    }
}
