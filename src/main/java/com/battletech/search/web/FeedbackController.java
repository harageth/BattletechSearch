package com.battletech.search.web;

import com.battletech.search.model.SubmissionKind;
import com.battletech.search.services.SubmissionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * The feedback form (user, 2026-12-11): visitors report wrong results or ask for a search the site doesn't
 * understand. Linked from the results page and the error (with the search filled in) and from every footer.
 * Submissions are read on the admin port (admin/SubmissionsEndpoint).
 */
@Controller
public class FeedbackController {
  static final String TOO_MANY = "We've had a lot of reports in the last hour. Please try again later.";
  static final String NO_MESSAGE = "Please tell us what went wrong, or what you'd like to search for.";
  static final String MESSAGE_TOO_LONG =
      "Please keep the message under " + SubmissionService.MESSAGE_LENGTH + " characters.";
  static final String QUERY_TOO_LONG =
      "Please keep the search under " + SubmissionService.QUERY_LENGTH + " characters.";
  static final String NO_KIND = "Please pick what it's about.";

  private final SubmissionService submissions;

  public FeedbackController(SubmissionService submissions) {
    this.submissions = submissions;
  }

  /** What the form sends; kind is text, so a bad value is a message on the form, not an error page. */
  @Data
  @NoArgsConstructor
  public static class SubmissionForm {
    String kind;
    String query;
    String message;
    // the honeypot: hidden from people, so only a bot fills it in. Not a name like "website" or "email",
    // which a browser's autofill might fill in for a person (Sonnet's review)
    String leaveEmpty;
  }

  @GetMapping("/feedback")
  public String form(@RequestParam(required = false) String query, @RequestParam(required = false) String kind,
      Model model) {
    SubmissionForm form = new SubmissionForm();
    form.setQuery(query == null ? null : cut(query.strip(), SubmissionService.QUERY_LENGTH));
    form.setKind(SubmissionKind.fromName(kind).orElse(SubmissionKind.WRONG_RESULTS).name());
    return show(form, model);
  }

  @PostMapping("/feedback")
  public String send(@ModelAttribute SubmissionForm form, HttpServletRequest request, HttpServletResponse response,
      Model model, RedirectAttributes redirect) {
    form.setQuery(clean(form.getQuery()));
    form.setMessage(clean(form.getMessage()));
    String query = blankToNull(form.getQuery());
    if (query != null) {
      redirect.addAttribute("query", query);
    }
    if (blankToNull(form.getLeaveEmpty()) != null) {
      // a bot: it's told it worked, and nothing is saved or counted
      return "redirect:/feedback/thanks";
    }
    String message = blankToNull(form.getMessage());
    var kind = SubmissionKind.fromName(form.getKind());
    // so the right button is checked again if the form is shown again ("other" from a hand-made post)
    kind.ifPresent(found -> form.setKind(found.name()));
    String problem = kind.isEmpty() ? NO_KIND
        : message == null ? NO_MESSAGE
        : message.length() > SubmissionService.MESSAGE_LENGTH ? MESSAGE_TOO_LONG
        : query != null && query.length() > SubmissionService.QUERY_LENGTH ? QUERY_TOO_LONG
        : null;
    if (problem != null) {
      response.setStatus(HttpStatus.BAD_REQUEST.value());
      model.addAttribute("problem", problem);
      return show(form, model);
    }
    // the visitor's address: behind a proxy, Tomcat takes it from X-Forwarded-For when the proxy's address is
    // trusted (server.forward-headers-strategy, set in k8s/base/deployment.yaml); otherwise it's the proxy's

    if (submissions.submit(kind.get(), query, message, request.getRemoteAddr()) == SubmissionService.Outcome.TOO_MANY) {
      response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
      model.addAttribute("problem", TOO_MANY);
      return show(form, model);
    }
    return "redirect:/feedback/thanks";
  }

  @GetMapping("/feedback/thanks")
  public String thanks(@RequestParam(required = false) String query, Model model) {
    model.addAttribute("sent", true);
    model.addAttribute("query", blankToNull(query));
    return "feedback";
  }

  private static String show(SubmissionForm form, Model model) {
    model.addAttribute("submission", form);
    model.addAttribute("kinds", SubmissionKind.values());
    model.addAttribute("queryLength", SubmissionService.QUERY_LENGTH);
    model.addAttribute("messageLength", SubmissionService.MESSAGE_LENGTH);
    return "feedback";
  }

  /**
   * A browser sends a textarea's line breaks as CRLF, but its maxlength counts each as one (Sonnet's review), so
   * they become LF before the length is checked. Other control characters are dropped: Postgres can't store a NUL
   * in text, which failed the save after the visitor's place in the limit was taken (Haiku's review).
   */
  static String clean(String text) {
    return text == null ? null : text.replace("\r\n", "\n").replaceAll("[\\p{Cc}&&[^\\t\\n]]", "");
  }

  private static String blankToNull(String text) {
    return text == null || text.isBlank() ? null : text.strip();
  }

  // without splitting a surrogate pair
  private static String cut(String text, int length) {
    if (text.length() <= length) {
      return text;
    }
    int end = Character.isHighSurrogate(text.charAt(length - 1)) ? length - 1 : length;
    return text.substring(0, end);
  }
}
