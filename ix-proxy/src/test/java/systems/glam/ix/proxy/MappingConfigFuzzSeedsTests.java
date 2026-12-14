package systems.glam.ix.proxy;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import software.sava.core.accounts.PublicKey;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/// Each committed `mappingConfig` seed reaches the outcome its name promises: the parser
/// admits it with the entries it holds, or refuses it with the message of the rule it
/// breaks. The replay test only shows that no seed escapes the harness.
final class MappingConfigFuzzSeedsTests {

  private static final Path SEEDS = Path.of("src/test/resources/fuzz/mappingConfig");

  /// A seed's outcome: the environment, the program and the number of entries of an admitted
  /// document, or the whole refusal message.
  private record Outcome(String environment, String program, int entries, String refusal) {
  }

  private static Outcome admits(final String environment, final String program, final int entries) {
    return new Outcome(environment, program, entries, null);
  }

  private static Outcome refused(final String message) {
    return new Outcome(null, null, -1, message);
  }

  private static final String SYSTEM = "11111111111111111111111111111111";
  private static final String PROXY = "Gco1pcjxCMYjKJjSNJ7mKV7qezeUTE7arXJgy7PAPNRc";
  private static final String FIRST_ENTRY = "fuzz " + SYSTEM + " instructions[0]";

  private static final Map<String, Outcome> EXPECTED = Map.ofEntries(
      Map.entry("system-production.json", admits("production", SYSTEM, 14)),
      Map.entry("kamino-production.json", admits("production", "KLend2g3cP87fffoy8q1mQqGKjrxjC8boSyAYavgmjD", 66)),
      Map.entry("marinade-staging.json", admits("staging", "MarBmsSgKXdrN1egZf5sqe1TMai9K1rChYNDJgjq7aD", 29)),
      Map.entry("no-instructions", admits("fuzz", SYSTEM, 0)),
      Map.entry("empty-object", refused("fuzz: schema_version undefined is not 1")),
      Map.entry("malformed-utf8-environment", refused("fuzz: is not JSON: malformed UTF-8 at offset 36")),
      Map.entry("supplied-accounts", admits("fuzz", SYSTEM, 2)),
      Map.entry("supplied-optional-false", refused(FIRST_ENTRY + " supplied_accounts[2]: optional must be true when present")),
      Map.entry("supplied-of-out-of-range", refused(FIRST_ENTRY
          + ": supplied_accounts[0] names source position 3, which is out of range of 3")),
      Map.entry("supplied-required-after-optional", refused(FIRST_ENTRY
          + ": supplied_accounts[1] is required after an optional one; optional accounts trail")),
      Map.entry("supplied-on-passthrough", refused(FIRST_ENTRY + ": a passthrough entry carries no \"supplied_accounts\"")),
      Map.entry("supplied-of-omittable", refused(FIRST_ENTRY
          + ": supplied_accounts[0] names source position 3, which a client may leave out; an absent run would shift it")),
      Map.entry("supplied-behind-omittable-seat", refused(FIRST_ENTRY
          + ": supplied_accounts follow seat 5, which a client may leave out; an absent one would shift them")),
      Map.entry("supplied-of-program-id", refused(FIRST_ENTRY
          + ": supplied_accounts[0] names source position 2, which a client may pass as the program id; an absent optional names no account")),
      Map.entry("cctp-production.json", admits("production", "CCTPV2vPZJS2u2BBsUoscuikbYjnpFmbFsvVuJdgUMQe", 25)),
      Map.entry("supplied-at-account-index", admits("fuzz", SYSTEM, 2)),
      Map.entry("supplied-at-account-index-signs", refused(FIRST_ENTRY
          + ": the supplied account at account index 2 signs; a supplied account never signs")),
      Map.entry("supplied-at-account-index-from-a-supplied-account", refused(FIRST_ENTRY
          + ": the supplied account at account index 2 derives from account index 4, which the context supplies; a mapper resolves no supplied account for another")),
      Map.entry("supplied-at-account-index-out-of-range", refused(FIRST_ENTRY
          + ": the supplied account at account index 2 derives from account index 7, which is out of range of 7")),
      Map.entry("supplied-at-account-index-from-an-omittable-position", refused(FIRST_ENTRY
          + ": the supplied account at account index 2 derives from account index 7, which a client may leave out")),
      Map.entry("supplied-at-account-index-long-constant", refused(FIRST_ENTRY
          + ": the supplied account at account index 2 has a constant seed longer than 32 bytes")),
      Map.entry("supplied-at-account-index-unknown-seed-kind", refused(FIRST_ENTRY
          + " destination_accounts[2] derivation seeds[0]: unknown seed kind pda"))
  );

  /// What a hand-written seed that admits is named for, in the model the parser builds of it.
  private static final Map<String, Consumer<List<InstructionEntry>>> ENTRIES = Map.of(
      "supplied-accounts", entries -> {
        final var priced = assertInstanceOf(InstructionEntry.Mapped.class, entries.getFirst());
        assertEquals(List.of(
            new SuppliedAccount("price_oracle", List.of(0), false),
            new SuppliedAccount("reserve", List.of(), false),
            new SuppliedAccount("market", List.of(1, 0), true)
        ), priced.suppliedAccounts());
        assertInstanceOf(InstructionEntry.Passthrough.class, entries.get(1));
      },
      "supplied-at-account-index", entries -> {
        final var routed = assertInstanceOf(InstructionEntry.Mapped.class, entries.getFirst());
        assertEquals(List.of(
            new DestinationAccount.Dynamic(0, DynamicAccountName.GLAM_STATE, true, false),
            new DestinationAccount.Static(1, PublicKey.fromBase58Encoded(SYSTEM), false, false),
            new DestinationAccount.Supplied(2, "routes", false, false, new Derivation(PublicKey.fromBase58Encoded(PROXY), List.of(
                new Derivation.Const(new byte[]{'r', 'o', 'u', 't', 'e', 's'}),
                new Derivation.Account(0),
                new Derivation.Account(3),
                new Derivation.Account(5),
                new Derivation.Arg("params.protocol")
            ))),
            new DestinationAccount.Source(3, 0, false, false, false),
            new DestinationAccount.Supplied(4, "ledger", true, false, null),
            new DestinationAccount.Source(5, 2, false, false, true),
            new DestinationAccount.Source(6, 1, false, false, false)
        ), routed.destinationAccounts());
        assertEquals(List.of(new SuppliedAccount("oracle", List.of(1), true)), routed.suppliedAccounts());
        assertInstanceOf(InstructionEntry.Passthrough.class, entries.get(1));
      }
  );

  /// What a refused seed is named for where another document draws the same refusal, read
  /// from its bytes.
  private static final Map<String, Consumer<byte[]>> JSON = Map.of(
      // an object with an environment and no schema_version draws this refusal too
      "empty-object", bytes -> assertEquals(Map.of(), Json.object(Json.read(bytes))),
      // and so does `optional` as null
      "supplied-optional-false", bytes -> {
        final var market = Json.object(Json.array(firstEntry(bytes).get("supplied_accounts")).get(2));
        assertEquals(Boolean.FALSE, market.get("optional"));
      },
      // the member alone draws the refusal, whatever it holds
      "supplied-on-passthrough", bytes ->
          assertEquals(List.of(Map.of("role", "price_oracle")), firstEntry(bytes).get("supplied_accounts")),
      // an array holding the label draws the refusal of the label
      "supplied-at-account-index-unknown-seed-kind", bytes -> {
        final var routes = Json.object(Json.array(firstEntry(bytes).get("destination_accounts")).get(2));
        final var seed = Json.object(Json.array(Json.object(routes.get("derivation")).get("seeds")).getFirst());
        assertEquals("pda", seed.get("kind"));
      },
      // the member's name is no part of the refusal: with a letter in the malformed byte's
      // place, the environment reads with that letter, whichever letter it is
      "malformed-utf8-environment", bytes -> {
        for (final char letter : new char[]{'X', 'Y'}) {
          final byte[] repaired = bytes.clone();
          repaired[36] = (byte) letter;
          assertEquals("f" + letter + "uzz", Json.object(Json.read(repaired)).get("environment"));
        }
      }
  );

  private static Map<String, Object> firstEntry(final byte[] bytes) {
    return Json.object(Json.array(Json.object(Json.read(bytes)).get("instructions")).getFirst());
  }

  @TestFactory
  Stream<DynamicTest> everySeedReachesItsOutcome() throws IOException {
    final var files = Files.list(SEEDS).sorted(Comparator.comparing(path -> path.getFileName().toString())).toList();
    assertEquals(EXPECTED.keySet(), files.stream().map(path -> path.getFileName().toString()).collect(Collectors.toSet()),
        "every seed has an expected outcome and every expected outcome a seed");
    ENTRIES.keySet().forEach(name -> assertTrue(EXPECTED.containsKey(name) && EXPECTED.get(name).refusal() == null,
        name + " pins entries, so it is a seed that admits"));
    JSON.keySet().forEach(name -> assertTrue(EXPECTED.containsKey(name) && EXPECTED.get(name).refusal() != null,
        name + " pins its JSON, so it is a seed that is refused"));
    return files.stream().map(file -> DynamicTest.dynamicTest(file.getFileName().toString(), () -> {
      final byte[] bytes;
      try {
        bytes = Files.readAllBytes(file);
      } catch (final IOException e) {
        throw new UncheckedIOException(e);
      }
      MappingConfigFuzz.fuzzerTestOneInput(bytes);
      final var name = file.getFileName().toString();
      final var expected = EXPECTED.get(name);
      if (expected.refusal() == null) {
        final var document = MappingDocumentParser.parse(bytes, "fuzz");
        assertEquals(expected.environment(), document.environment());
        assertEquals(PublicKey.fromBase58Encoded(expected.program()), document.programId());
        assertEquals(expected.entries(), document.instructions().size());
        final var entries = ENTRIES.get(name);
        if (entries != null) {
          entries.accept(document.instructions());
        }
      } else {
        final var refusal = assertThrows(MappingDocumentException.class, () -> MappingDocumentParser.parse(bytes, "fuzz"));
        assertEquals(expected.refusal(), refusal.getMessage());
        final var json = JSON.get(name);
        if (json != null) {
          json.accept(bytes);
        }
      }
    }));
  }
}
