/*
 * Licensed under the Apache License, Version 2.0 (the “License”);
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an “AS IS” BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.crapi.config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.crapi.entity.User;
import com.crapi.enums.ERole;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import org.junit.Before;
import org.junit.Test;
import org.springframework.test.util.ReflectionTestUtils;

public class JwtProviderTest {

  private RSAKey signingKey;
  private JwtProvider jwtProvider;

  @Before
  public void setUp() throws Exception {
    signingKey =
        new RSAKeyGenerator(2048)
            .keyUse(KeyUse.SIGNATURE)
            .algorithm(JWSAlgorithm.RS256)
            .keyID("crapi-test-key")
            .generate();
    String encodedJwks =
        Base64.getEncoder()
            .encodeToString(new JWKSet(signingKey).toString(false).getBytes(StandardCharsets.UTF_8));
    jwtProvider = new JwtProvider(encodedJwks);
    ReflectionTestUtils.setField(jwtProvider, "jwtExpiration", "60000");
  }

  @Test
  public void acceptsGeneratedRs256Token() throws Exception {
    User user = new User("owner@example.test", "5555555555", "password", ERole.ROLE_USER);
    String token = jwtProvider.generateJwtToken(user);

    assertTrue(jwtProvider.validateJwtToken(token));
    assertEquals("owner@example.test", jwtProvider.getUserNameFromJwtToken(token));
  }

  @Test
  public void rejectsHs256TokenSignedWithPublicKeyMaterial() throws Exception {
    String publicKeySecret =
        Base64.getEncoder().encodeToString(signingKey.toPublicKey().getEncoded());
    SignedJWT token =
        new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.HS256).build(), validClaims("admin@example.test"));
    token.sign(new MACSigner(publicKeySecret.getBytes(StandardCharsets.UTF_8)));

    assertFalse(jwtProvider.validateJwtToken(token.serialize()));
  }

  @Test
  public void rejectsJkuHeaderWithoutFetchingItsUrl() throws Exception {
    RSAKey attackerKey =
        new RSAKeyGenerator(2048)
            .keyUse(KeyUse.SIGNATURE)
            .algorithm(JWSAlgorithm.RS256)
            .keyID("attacker-key")
            .generate();
    SignedJWT token =
        new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.RS256)
                .jwkURL(URI.create("http://127.0.0.1:9/attacker-jwks.json"))
                .keyID(attackerKey.getKeyID())
                .build(),
            validClaims("admin@example.test"));
    token.sign(new RSASSASigner(attackerKey));

    assertFalse(jwtProvider.validateJwtToken(token.serialize()));
  }

  @Test
  public void rejectsExpiredToken() throws Exception {
    JWTClaimsSet expiredClaims =
        new JWTClaimsSet.Builder()
            .subject("owner@example.test")
            .expirationTime(new Date(System.currentTimeMillis() - 1000))
            .build();
    SignedJWT token =
        new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.RS256).build(), expiredClaims);
    token.sign(new RSASSASigner(signingKey));

    assertFalse(jwtProvider.validateJwtToken(token.serialize()));
  }

  @Test
  public void publicJwksDoesNotExposePrivateKeyMaterial() {
    assertFalse(jwtProvider.getPublicJwkSet().contains("\"d\""));
    assertFalse(jwtProvider.getPublicJwkSet().contains("\"p\""));
    assertFalse(jwtProvider.getPublicJwkSet().contains("\"q\""));
  }

  private JWTClaimsSet validClaims(String subject) {
    return new JWTClaimsSet.Builder()
        .subject(subject)
        .expirationTime(new Date(System.currentTimeMillis() + 60_000))
        .build();
  }
}
