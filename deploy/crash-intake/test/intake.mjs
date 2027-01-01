#!/usr/bin/env node
/**
 * The intake, driven over real HTTP.
 *
 * Three phases, because two of them need the store to start empty:
 *
 *   node test/intake.mjs              the shape of a report, the caps, the reads
 *   node test/intake.mjs memory       the heap fields and the dead process's own numbers
 *   node test/intake.mjs stops        a native crash and an eviction are two causes
 *   node test/intake.mjs rate         the per-address allowance
 *   node test/intake.mjs retention    the sweep, with RETENTION_DAYS set to 0
 *
 * Each phase wants a fresh `rm -rf .wrangler/state` and a running
 * `npx wrangler dev`. See README.md.
 */

const BASE = process.env.BASE_URL ?? "http://127.0.0.1:8787";
const TOKEN = process.env.READ_TOKEN ?? "test-token";
const RATE = Number(process.env.RATE_PER_MINUTE ?? "10");
const phase = process.argv[2] ?? "shape";

let passed = 0;
let failed = 0;

function check(name, ok, detail = "") {
  if (ok) {
    passed += 1;
    console.log(`  PASS  ${name}`);
  } else {
    failed += 1;
    console.log(`  FAIL  ${name}${detail ? "  <- " + detail : ""}`);
  }
}

function report(extra = {}) {
  return {
    stack:
      "java.lang.IllegalStateException: probe\n\tat khaled.hassan.tune13.Probe.run(Probe.kt:1)\n\tat android.os.Handler.dispatchMessage(Handler.java:106)",
    breadcrumbs: ["opened settings", "toggled a switch"],
    screen: "settings",
    appVersion: "1.18.11",
    versionCode: 11811,
    device: "Google Pixel 7",
    osVersion: "Android 15 (API 35)",
    locale: "en-US",
    occurredAt: "2026-12-31T07:00:00Z",
    ...extra,
  };
}

const post = (body, headers = { "content-type": "application/json" }) =>
  fetch(`${BASE}/crash`, {
    method: "POST",
    headers,
    body: typeof body === "string" ? body : JSON.stringify(body),
  });

const read = (path, token = TOKEN) =>
  fetch(`${BASE}${path}`, token ? { headers: { authorization: `Bearer ${token}` } } : {});

async function shape() {
  console.log(`[1] Health and routing  (${BASE})`);
  check("GET /health is 200", (await fetch(`${BASE}/health`)).status === 200);
  check("GET /crash is 405", (await fetch(`${BASE}/crash`)).status === 405);
  check("GET /nope is 404", (await fetch(`${BASE}/nope`)).status === 404);

  console.log("[2] A real report lands, and can be read back");
  const posted = await post(report({ songTitle: "a title the phone would never send" }));
  const accepted = await posted.json();
  check("POST /crash is 200", posted.status === 200, `got ${posted.status}`);
  check("the answer carries an id", typeof accepted.id === "string" && accepted.id.length > 20, JSON.stringify(accepted));

  const list = await read("/reports?limit=50");
  const listed = await list.json();
  check("GET /reports is 200 with the token", list.status === 200, `got ${list.status}`);
  check(
    "the report is in the list",
    Array.isArray(listed.reports) && listed.reports.some((row) => row.id === accepted.id),
    JSON.stringify(listed).slice(0, 200),
  );

  const one = await read(`/reports/${encodeURIComponent(accepted.id)}`);
  const detail = await one.json();
  check("GET /reports/{id} is 200", one.status === 200, `got ${one.status}`);
  check("the stack is stored whole", detail.report?.stack === report().stack);
  check("the breadcrumbs are stored", detail.report?.breadcrumbs === JSON.stringify(report().breadcrumbs));
  check("version and device are stored", detail.report?.app_version === "1.18.11" && detail.report?.device === "Google Pixel 7");
  check(
    "a field outside the allow-list is not stored",
    !JSON.stringify(detail).includes("songTitle") && !JSON.stringify(detail).includes("a title the phone would never send"),
  );

  console.log("[3] Reads are closed without the token");
  check("GET /reports without a token is 401", (await read("/reports", null)).status === 401);
  check("GET /reports with a wrong token is 401", (await read("/reports", "wrong")).status === 401);

  console.log("[4] What is refused");
  const noStack = await post({ breadcrumbs: ["nothing"] });
  check("a body with no stack is 400", noStack.status === 400, `got ${noStack.status}`);
  const huge = await post(JSON.stringify({ stack: "x".repeat(70000) }));
  check("a body over the cap is 413", huge.status === 413, `got ${huge.status}`);
  const text = await post(JSON.stringify(report()), { "content-type": "text/plain" });
  check("a body that is not JSON is 400", text.status === 400, `got ${text.status}`);
  const broken = await post("{not json");
  check("a body that is not parseable is 400", broken.status === 400, `got ${broken.status}`);

  console.log("[5] Reports of one bug land in one cause");
  const firstOfCause = report({
    stack: "java.lang.IllegalStateException: one\n\tat khaled.hassan.tune13.Probe.run(Probe.kt:1)\n\tat android.os.Handler.run(Handler.java:1)",
    deviceClass: "low",
    kind: "crash",
  });
  const secondOfCause = report({
    stack: "java.lang.IllegalStateException: two\n\tat khaled.hassan.tune13.Probe.run(Probe.kt:99)\n\tat android.os.Handler.run(Handler.java:2)",
    deviceClass: "high",
    kind: "crash",
  });
  const otherCause = report({
    stack: "java.lang.OutOfMemoryError: three\n\tat khaled.hassan.tune13.Other.run(Other.kt:1)",
    deviceClass: "low",
    kind: "crash",
  });
  for (const body of [firstOfCause, secondOfCause, otherCause]) await post(body);

  const groupedResponse = await read("/reports?group=cause");
  const grouped = await groupedResponse.json();
  check("GET /reports?group=cause is 200 with the token", groupedResponse.status === 200, `got ${groupedResponse.status}`);
  check("it answers groups", Array.isArray(grouped.groups), JSON.stringify(grouped).slice(0, 200));

  const same = (grouped.groups ?? []).find((group) => group.cause.includes("IllegalStateException"));
  check("two line numbers and two device classes are one cause", same?.count >= 2, JSON.stringify(same));
  check(
    "the cause is the exception and our own frame, with no line numbers",
    !!same && same.cause.includes("khaled.hassan.tune13.Probe.run") && !same.cause.includes("Probe.kt"),
    JSON.stringify(same?.cause),
  );
  check(
    "the device classes are counted apart",
    same?.deviceClasses?.low >= 1 && same?.deviceClasses?.high >= 1,
    JSON.stringify(same?.deviceClasses),
  );

  const oom = (grouped.groups ?? []).find((group) => group.cause.includes("OutOfMemoryError"));
  check("a different exception is its own cause", !!oom && oom.count === 1, JSON.stringify(oom));
}

/**
 * What the phone has always sent and the store used to drop.
 *
 * Before this phase existed the intake kept eleven of the sixteen fields a
 * report carries, so no stored report could say how full the heap was or
 * whether the app was in front. These checks fail on that intake: every field
 * comes back `undefined` rather than a number.
 */
async function memory() {
  console.log("[7] The heap fields and the dead process's own numbers");
  const body = report({
    kind: "stop",
    deviceClass: "mid",
    memoryClassMb: 192,
    freeMemoryMb: 84,
    heapUsedMb: 121,
    foreground: true,
    sessionAgeMs: 4_500_000,
    exitPssMb: 214,
    exitRssMb: 231,
    exitImportance: 4,
    stack: "app stopped: killed for memory\nRssHwmKb: 236544",
  });
  const posted = await post(body);
  check("a report with the heap fields is accepted", posted.status === 200, `got ${posted.status}`);
  const id = (await posted.json()).id;

  const detail = await (await read(`/reports/${encodeURIComponent(id)}`)).json();
  const row = detail.report ?? {};
  check("the memory class is stored", row.memory_class_mb === 192, String(row.memory_class_mb));
  check("free memory is stored", row.free_memory_mb === 84, String(row.free_memory_mb));
  check("the heap in use is stored", row.heap_used_mb === 121, String(row.heap_used_mb));
  check("whether the app was in front is stored", Number(row.foreground) === 1, String(row.foreground));
  check("the session age is stored", row.session_age_ms === 4_500_000, String(row.session_age_ms));
  check("the dead process's PSS is stored", row.exit_pss_mb === 214, String(row.exit_pss_mb));
  check("the dead process's RSS is stored", row.exit_rss_mb === 231, String(row.exit_rss_mb));
  check("the dead process's importance is stored", row.exit_importance === 4, String(row.exit_importance));

  const listed = await (await read("/reports?limit=50")).json();
  const inList = (listed.reports ?? []).find((candidate) => candidate.id === id);
  check(
    "the list carries the same numbers, so a sweep can be read without opening each report",
    inList?.memory_class_mb === 192 && inList?.heap_used_mb === 121 && inList?.exit_pss_mb === 214,
    JSON.stringify(inList),
  );

  const wildResponse = await post(report({ heapUsedMb: 9e15, exitImportance: -40, foreground: "yes" }));
  check("a wild number is still accepted", wildResponse.status === 200, `got ${wildResponse.status}`);
  const wildId = (await wildResponse.json()).id;
  const wildRow = (await (await read(`/reports/${encodeURIComponent(wildId)}`)).json()).report ?? {};
  check("a number past any phone is clamped", wildRow.heap_used_mb <= 1_000_000, String(wildRow.heap_used_mb));
  check("a negative importance reads as unknown", wildRow.exit_importance === -1, String(wildRow.exit_importance));
  check("a truthy string is not a yes", Number(wildRow.foreground) === 0, String(wildRow.foreground));
}

/**
 * A native crash, an eviction and an ANR are three faults, not one.
 *
 * They all begin `app stopped:`, which is how the grouped read used to count
 * them as a single cause: the fingerprint took the text before the first colon.
 * Fifty native crashes and seventeen evictions came out as one row.
 */
async function stops() {
  console.log("[8] The reason a process stopped is part of its cause");
  const native = report({ kind: "stop", stack: "app stopped: native crash\nSIGSEGV SEGV_ACCERR" });
  const memoryStop = report({ kind: "stop", stack: "app stopped: killed for memory" });
  const anr = report({ kind: "anr", stack: "app stopped: anr\nInput dispatching timed out" });
  const secondNative = report({ kind: "stop", stack: "app stopped: native crash\nSIGSEGV SEGV_MAPERR" });

  // Counted as a delta, so a store that already holds reports from an earlier
  // phase cannot make this pass or fail for the wrong reason.
  const before = await (await read("/reports?group=cause")).json();
  const countOf = (groups, text) =>
    (groups ?? []).filter((group) => group.cause.includes(text)).reduce((sum, group) => sum + group.count, 0);
  const beforeNative = countOf(before.groups, "native crash");
  const beforeMemory = countOf(before.groups, "killed for memory");

  for (const body of [native, memoryStop, anr, secondNative]) await post(body);

  const grouped = await (await read("/reports?group=cause")).json();
  const groups = grouped.groups ?? [];
  const found = (text) => groups.find((group) => group.cause.includes(text));
  const names = JSON.stringify(groups.map((group) => group.cause));

  check("an eviction is its own cause", !!found("killed for memory"), names);
  check("a native crash is its own cause", !!found("native crash"), names);
  check("an ANR is its own cause", !!found("app stopped: anr"), names);
  check(
    "two native crashes with different signals are still one cause",
    countOf(groups, "native crash") - beforeNative === 2,
    JSON.stringify(found("native crash")),
  );
  check(
    "the eviction is not counted with them",
    countOf(groups, "killed for memory") - beforeMemory === 1 &&
      countOf(groups, "native crash") - beforeNative === 2,
    JSON.stringify(groups.map((group) => `${group.cause}=${group.count}`)),
  );
}

async function rate() {
  console.log(`[5] The per-address allowance (${RATE} a minute)`);
  const statuses = [];
  for (let index = 0; index < RATE + 5; index += 1) {
    const response = await post(report());
    statuses.push(response.status);
    if (response.status === 429) {
      check("the refusal names a wait", Number(response.headers.get("retry-after")) > 0);
      break;
    }
  }
  const refusals = statuses.filter((status) => status === 429).length;
  check(`exactly ${RATE} are answered and the rest refused`, statuses.filter((s) => s === 200).length === RATE && refusals >= 1, statuses.join(","));
}

async function retention() {
  console.log("[6] The sweep (RETENTION_DAYS=0: nothing survives the next write)");
  const first = await (await post(report())).json();
  check("the first report lands", typeof first.id === "string");
  const second = await post(report());
  check("the second report lands", second.status === 200, `got ${second.status}`);
  const list = await (await read("/reports?limit=50")).json();
  check(
    "the first is gone, the second is there",
    Array.isArray(list.reports) && list.reports.length === 1 && list.reports[0].id !== first.id,
    JSON.stringify(list.reports?.map((row) => row.id)),
  );
}

const phases = { shape, memory, stops, rate, retention };
const run = phases[phase];
if (!run) {
  console.error(`unknown phase ${phase}: use shape, memory, stops, rate or retention`);
  process.exit(2);
}
await run();
console.log(`\n--- ${passed}/${passed + failed} checks passed ---`);
process.exit(failed === 0 ? 0 : 1);
