package com.battletech.search.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.battletech.search.TestcontainersConfiguration;
import com.battletech.search.entities.Submission;
import com.battletech.search.model.SubmissionKind;
import com.battletech.search.model.SubmissionStatus;
import com.battletech.search.repositories.SubmissionRepository;
import com.battletech.search.services.SubmissionService;
import java.util.List;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The feedback form against the real table (V3_30). The rate limit is shared by the whole app, so each test
 * sends from its own address.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class FeedbackControllerTest {
  @Autowired
  MockMvc mvc;

  @Autowired
  SubmissionRepository repository;

  @BeforeEach
  void empty() {
    repository.deleteAll();
  }

  private List<Submission> saved() {
    return StreamSupport.stream(repository.findAll().spliterator(), false).toList();
  }

  private static MockHttpServletRequestBuilder send(String from, String kind, String query, String message) {
    MockHttpServletRequestBuilder request = post("/feedback").with(r -> {
      r.setRemoteAddr(from);
      return r;
    });
    if (kind != null) {
      request.param("kind", kind);
    }
    if (query != null) {
      request.param("query", query);
    }
    if (message != null) {
      request.param("message", message);
    }
    return request;
  }

  @Test
  void theFormOpensWithTheSearchFilledIn() throws Exception {
    mvc.perform(get("/feedback").param("query", "heavy mechs with 2 ppc").param("kind", "NEW_SEARCH"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("value=\"heavy mechs with 2 ppc\"")))
        .andExpect(content().string(containsString("value=\"NEW_SEARCH\" checked")))
        .andExpect(content().string(containsString("name=\"leaveEmpty\"")));
    // no search, or a kind that doesn't exist: wrong results is picked
    mvc.perform(get("/feedback").param("kind", "<script>"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("value=\"WRONG_RESULTS\" checked")));
  }

  @Test
  void whatWasTypedIsShownAsText() throws Exception {
    // the form shown again after a problem, with markup in both fields (Sonnet and Haiku, reviewing the form)
    mvc.perform(send("10.6.0.1", "LOST", "\"><img src=x onerror=alert(1)>", "</textarea><script>alert(1)</script>"))
        .andExpect(status().isBadRequest())
        .andExpect(content().string(containsString("&quot;&gt;&lt;img src=x onerror=alert(1)&gt;")))
        .andExpect(content().string(containsString("&lt;/textarea&gt;&lt;script&gt;alert(1)&lt;/script&gt;")))
        .andExpect(content().string(not(containsString("<script>alert"))))
        .andExpect(content().string(not(containsString("<img src=x"))));
    mvc.perform(get("/feedback").param("query", "\"><script>alert(1)</script>"))
        .andExpect(content().string(not(containsString("<script>alert"))));
  }

  @Test
  void lineBreaksCountOnceAndControlCharactersAreDropped() throws Exception {
    // a browser sends a line break as CRLF; the form's maxlength counts it as one
    String lines = "a\r\n".repeat(SubmissionService.MESSAGE_LENGTH / 2);
    mvc.perform(send("10.7.0.1", "OTHER", "mechs\u0000", lines)).andExpect(status().is3xxRedirection());
    // Postgres can't store a NUL: it failed the save, after the visitor's place was taken (Haiku)
    mvc.perform(send("10.7.0.1", "OTHER", null, "a\u0000b\u0007c\td")).andExpect(status().is3xxRedirection());
    mvc.perform(send("10.7.0.1", "OTHER", null, "\u0000\u0001")).andExpect(status().isBadRequest());
    assertThat(saved()).extracting(Submission::getMessage)
        .containsExactlyInAnyOrder("a\n".repeat(SubmissionService.MESSAGE_LENGTH / 2).strip(), "abc\td");
    assertThat(saved()).extracting(Submission::getQuery).contains("mechs");
  }

  @Test
  void aKindInAnyCaseIsCheckedWhenTheFormIsShownAgain() throws Exception {
    mvc.perform(send("10.8.0.1", "new_search", null, " "))
        .andExpect(status().isBadRequest())
        .andExpect(content().string(containsString("value=\"NEW_SEARCH\" checked")))
        // and the problem is tied to the message box
        .andExpect(content().string(containsString("aria-describedby=\"feedback-problem\"")));
  }

  @Test
  void savesASubmissionAndSaysThanks() throws Exception {
    mvc.perform(send("10.1.0.1", "WRONG_RESULTS", "  heavy mechs with 2 ppc ", " The WHM-6Rk has no XL engine "))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/feedback/thanks?query=heavy+mechs+with+2+ppc"));
    assertThat(saved()).singleElement().satisfies(submission -> {
      assertThat(submission.getKind()).isEqualTo(SubmissionKind.WRONG_RESULTS);
      assertThat(submission.getQuery()).isEqualTo("heavy mechs with 2 ppc");
      assertThat(submission.getMessage()).isEqualTo("The WHM-6Rk has no XL engine");
      assertThat(submission.getStatus()).isEqualTo(SubmissionStatus.NEW);
      assertThat(submission.getCreatedAt()).isNotNull();
    });
    mvc.perform(get("/feedback/thanks").param("query", "heavy mechs with 2 ppc"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Thanks!")))
        .andExpect(content().string(containsString("href=\"/search/?query=heavy%20mechs%20with%202%20ppc\"")));
  }

  @Test
  void theSearchIsOptional() throws Exception {
    mvc.perform(send("10.2.0.1", "OTHER", "  ", "Could you add aerospace fighters?"))
        .andExpect(redirectedUrl("/feedback/thanks"));
    assertThat(saved()).singleElement().extracting(Submission::getQuery).isNull();
  }

  @Test
  void aBotThatFillsInTheHiddenFieldIsThankedAndNothingIsSaved() throws Exception {
    mvc.perform(send("10.3.0.1", "OTHER", null, "Buy cheap watches").param("leaveEmpty", "http://spam.example"))
        .andExpect(redirectedUrl("/feedback/thanks"));
    assertThat(saved()).isEmpty();
  }

  @Test
  void problemsAreShownOnTheFormWithWhatWasTyped() throws Exception {
    mvc.perform(send("10.4.0.1", "WRONG_RESULTS", "heavy mechs", "   "))
        .andExpect(status().isBadRequest())
        .andExpect(content().string(containsString(FeedbackController.NO_MESSAGE.replace("'", "&#39;"))))
        .andExpect(content().string(containsString("value=\"heavy mechs\"")));
    mvc.perform(send("10.4.0.1", "DROPSHIPS", null, "hello"))
        .andExpect(status().isBadRequest())
        .andExpect(content().string(containsString(FeedbackController.NO_KIND.replace("'", "&#39;"))))
        .andExpect(content().string(containsString(">hello</textarea>")));
    mvc.perform(send("10.4.0.1", null, null, "hello")).andExpect(status().isBadRequest());
    mvc.perform(send("10.4.0.1", "OTHER", null, "x".repeat(SubmissionService.MESSAGE_LENGTH + 1)))
        .andExpect(status().isBadRequest());
    mvc.perform(send("10.4.0.1", "OTHER", "x".repeat(SubmissionService.QUERY_LENGTH + 1), "hello"))
        .andExpect(status().isBadRequest());
    // the longest of each fits the columns
    mvc.perform(send("10.4.0.1", "OTHER", "q".repeat(SubmissionService.QUERY_LENGTH),
        "m".repeat(SubmissionService.MESSAGE_LENGTH))).andExpect(status().is3xxRedirection());
    assertThat(saved()).hasSize(1);
  }

  @Test
  void tooManyFromOneVisitor() throws Exception {
    for (int i = 0; i < 5; i++) {
      mvc.perform(send("10.5.0.1", "OTHER", null, "report " + i)).andExpect(status().is3xxRedirection());
    }
    mvc.perform(send("10.5.0.1", "OTHER", null, "one more"))
        .andExpect(status().isTooManyRequests())
        .andExpect(content().string(containsString("try again later")))
        .andExpect(content().string(containsString(">one more</textarea>")));
    assertThat(saved()).hasSize(5);
    // a mistake on the form doesn't use up a place
    mvc.perform(send("10.5.0.2", "OTHER", null, "")).andExpect(status().isBadRequest());
    mvc.perform(send("10.5.0.2", "OTHER", null, "fine")).andExpect(status().is3xxRedirection());
  }

  @Test
  void theResultsAndTheErrorLinkToTheForm() throws Exception {
    mvc.perform(get("/search/").param("query", "mechs"))
        .andExpect(content().string(containsString(
            "href=\"/feedback?kind=WRONG_RESULTS&amp;query=mechs\">Report a problem with these results")));
    mvc.perform(get("/search/").param("query", "hevy mechs"))
        .andExpect(content().string(containsString("href=\"/feedback?kind=NEW_SEARCH&amp;query=hevy%20mechs\">Tell us")))
        .andExpect(content().string(not(containsString("Report a problem with these results"))));
    // and every page's footer
    for (String page : new String[] {"/", "/equipment", "/feedback"}) {
      mvc.perform(get(page)).andExpect(content().string(containsString("<a href=\"/feedback\">Feedback</a>")));
    }
  }
}
