import { afterEach, beforeEach, describe, it } from "node:test";
import assert from "node:assert/strict";
import {
  apiClient,
  clearCsrfToken,
  fetchCsrfToken,
} from "../src/lib/api-client.js";
import { CSRF_ROUTE } from "../src/utils/constants.js";

describe("apiClient CSRF synchronization", () => {
  const originalAdapter = apiClient.defaults.adapter;

  beforeEach(() => {
    clearCsrfToken();
  });

  afterEach(() => {
    apiClient.defaults.adapter = originalAdapter;
    clearCsrfToken();
  });

  it("fetches a fresh CSRF token from /api/auth/csrf before every mutating request using withCredentials: true", async () => {
    let csrfCallCount = 0;
    const seenRequests = [];

    apiClient.defaults.adapter = async (config) => {
      if (config.url === CSRF_ROUTE && config.method === "get") {
        csrfCallCount += 1;
        assert.equal(config.withCredentials, true);
        return {
          status: 200,
          statusText: "OK",
          headers: { "x-xsrf-token": `token-${csrfCallCount}` },
          data: { token: `token-${csrfCallCount}` },
          config,
        };
      }

      seenRequests.push({
        method: config.method,
        url: config.url,
        csrfHeader: config.headers?.["X-XSRF-TOKEN"],
        withCredentials: config.withCredentials,
      });

      return {
        status: 200,
        statusText: "OK",
        headers: {},
        data: { ok: true },
        config,
      };
    };

    assert.equal(apiClient.defaults.xsrfCookieName, null);
    assert.equal(apiClient.defaults.xsrfHeaderName, null);

    await apiClient.post(
      "/api/messages/get-messages",
      { id: "bob-2" },
      { headers: { "x-xsrf-token": "stale-lowercase-token" } }
    );
    await apiClient.post("/api/channels/create-channel", { name: "General" });

    assert.equal(csrfCallCount, 2);
    assert.equal(seenRequests[0].csrfHeader, "token-1");
    assert.equal(seenRequests[1].csrfHeader, "token-2");
    assert.equal(seenRequests[0].withCredentials, true);
    assert.equal(seenRequests[1].withCredentials, true);
  });

  it("does not fetch CSRF token for GET requests", async () => {
    let csrfCallCount = 0;

    apiClient.defaults.adapter = async (config) => {
      if (config.url === CSRF_ROUTE) {
        csrfCallCount += 1;
      }
      return {
        status: 200,
        statusText: "OK",
        headers: {},
        data: { id: "alice-1" },
        config,
      };
    };

    const res = await apiClient.get("/api/user/info");
    assert.equal(res.status, 200);
    assert.equal(csrfCallCount, 0);
  });

  it("coalesces concurrent CSRF token refreshes to avoid race conditions", async () => {
    let csrfCallCount = 0;
    const sentTokens = [];

    apiClient.defaults.adapter = async (config) => {
      if (config.url === CSRF_ROUTE) {
        csrfCallCount += 1;
        await new Promise((resolve) => setTimeout(resolve, 15));
        return {
          status: 200,
          statusText: "OK",
          headers: { "x-xsrf-token": "shared-fresh-token" },
          data: { token: "shared-fresh-token" },
          config,
        };
      }

      sentTokens.push(config.headers?.["X-XSRF-TOKEN"]);
      return {
        status: 200,
        statusText: "OK",
        headers: {},
        data: { ok: true },
        config,
      };
    };

    await Promise.all([
      apiClient.post("/api/messages/get-messages", { id: "bob-2" }),
      apiClient.post("/api/messages/mark-read", { chatType: "contact", targetId: "bob-2" }),
    ]);

    assert.equal(csrfCallCount, 1);
    assert.deepEqual(sentTokens, ["shared-fresh-token", "shared-fresh-token"]);
  });

  it("retries once on 403 with a fresh CSRF token and prevents infinite retries", async () => {
    let csrfCallCount = 0;
    let mutationAttempts = 0;

    apiClient.defaults.adapter = async (config) => {
      if (config.url === CSRF_ROUTE) {
        csrfCallCount += 1;
        return {
          status: 200,
          statusText: "OK",
          headers: { "x-xsrf-token": `token-${csrfCallCount}` },
          data: { token: `token-${csrfCallCount}` },
          config,
        };
      }

      mutationAttempts += 1;
      if (mutationAttempts === 1) {
        const err = new Error("Forbidden");
        err.config = config;
        err.response = { status: 403, headers: {}, data: { message: "Invalid CSRF" } };
        throw err;
      }

      return {
        status: 200,
        statusText: "OK",
        headers: {},
        data: { recovered: true },
        config,
      };
    };

    const res = await apiClient.post("/api/messages/get-messages", { id: "bob-2" });
    assert.equal(res.data.recovered, true);
    assert.equal(mutationAttempts, 2);
    assert.equal(csrfCallCount, 2);

    // Now test that repeated 403s do NOT retry infinitely
    mutationAttempts = 0;
    apiClient.defaults.adapter = async (config) => {
      if (config.url === CSRF_ROUTE) {
        return {
          status: 200,
          statusText: "OK",
          headers: { "x-xsrf-token": "fresh-token" },
          data: { token: "fresh-token" },
          config,
        };
      }
      mutationAttempts += 1;
      const err = new Error("Forbidden");
      err.config = config;
      err.response = { status: 403, headers: {}, data: { message: "Forbidden" } };
      throw err;
    };

    await assert.rejects(
      () => apiClient.post("/api/messages/get-messages", { id: "bob-2" }),
      (err) => err?.response?.status === 403
    );
    assert.equal(mutationAttempts, 2);
  });

  it("fails explicitly when CSRF token is missing from response.data.token even if response header is set", async () => {
    let mutationCalled = false;

    apiClient.defaults.adapter = async (config) => {
      if (config.url === CSRF_ROUTE) {
        return {
          status: 200,
          statusText: "OK",
          headers: { "x-xsrf-token": "header-only-token" },
          data: {},
          config,
        };
      }
      mutationCalled = true;
      return { status: 200, statusText: "OK", headers: {}, data: {}, config };
    };

    await assert.rejects(
      () => fetchCsrfToken(),
      /Failed to obtain CSRF token/
    );
    await assert.rejects(
      () => apiClient.post("/api/messages/get-messages", { id: "bob-2" }),
      /Failed to obtain CSRF token/
    );
    assert.equal(mutationCalled, false);
  });
});
