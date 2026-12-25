package com.battletech.search.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.battletech.search.TestcontainersConfiguration;
import com.battletech.search.repositories.SubmissionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

/**
 * The feedback form's rate limit behind the ingress, as k8s/base/deployment.yaml runs it: Tomcat takes the
 * visitor's address from X-Forwarded-For when the request comes from a trusted (private) address, here 127.0.0.1.
 * A real Tomcat, since MockMvc doesn't run Tomcat's valves.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = {"server.forward-headers-strategy=native", "management.server.port=0"})
@Import(TestcontainersConfiguration.class)
class ForwardedAddressTest {
  @LocalServerPort
  int port;

  @Autowired
  TestRestTemplate rest;

  @Autowired
  SubmissionRepository repository;

  @BeforeEach
  void empty() {
    repository.deleteAll();
  }

  private HttpStatusCode send(String forwardedFor, String message) {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
    headers.set("X-Forwarded-For", forwardedFor);
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("kind", "OTHER");
    form.add("message", message);
    return rest.postForEntity("http://127.0.0.1:" + port + "/feedback", new HttpEntity<>(form, headers), String.class)
        .getStatusCode();
  }

  @Test
  void eachVisitorBehindTheIngressHasTheirOwnLimit() {
    for (int i = 0; i < 5; i++) {
      assertThat(send("203.0.113.7", "report " + i).isError()).isFalse();
    }
    assertThat(send("203.0.113.7", "one more")).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    // a made-up address in front of the one the ingress added doesn't help: Tomcat stops at the first address,
    // from the right, that it doesn't trust
    assertThat(send("198.51.100.1, 203.0.113.7", "and another")).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    // another visitor through the same ingress isn't held back by the first
    assertThat(send("198.51.100.2", "a different visitor").isError()).isFalse();
    assertThat(repository.count()).isEqualTo(6);
  }
}
