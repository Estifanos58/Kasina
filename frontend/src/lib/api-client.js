import axios, { AxiosHeaders } from "axios";
import { CSRF_ROUTE, HOST } from "../utils/constants.js";

const MUTATING_METHODS = new Set(["post", "put", "patch", "delete"]);

let cachedCsrfToken = null;
let csrfFetchPromise = null;
let unauthorizedHandler = null;

function readCookie(name) {
  if (typeof document === "undefined" || !document.cookie) {
    return null;
  }
  const cookies = document.cookie.split(";");
  for (const part of cookies) {
    const trimmed = part.trim();
    if (trimmed.startsWith(`${name}=`)) {
      return decodeURIComponent(trimmed.slice(name.length + 1));
    }
  }
  return null;
}

export function getCsrfToken() {
  return readCookie("XSRF-TOKEN") || cachedCsrfToken;
}

export function clearCsrfToken() {
  cachedCsrfToken = null;
}

export function setUnauthorizedHandler(handler) {
  unauthorizedHandler = handler;
}

export const apiClient = axios.create({
  withCredentials: true,
  baseURL: HOST || undefined,
  timeout: 30000,
  xsrfCookieName: null,
  xsrfHeaderName: null,
});

function setSingleCsrfHeader(config, token) {
  const headers = AxiosHeaders.from(config.headers);
  headers.delete("X-XSRF-TOKEN");
  headers.set("X-XSRF-TOKEN", token);
  config.headers = headers;
}

export async function fetchCsrfToken() {
  if (!csrfFetchPromise) {
    csrfFetchPromise = apiClient
      .get(CSRF_ROUTE, { withCredentials: true })
      .then((res) => {
        const token =
          typeof res?.data?.token === "string" && res.data.token.trim()
            ? res.data.token.trim()
            : null;
        if (!token) {
          cachedCsrfToken = null;
          throw new Error("Failed to obtain CSRF token from server.");
        }
        cachedCsrfToken = token;
        return token;
      })
      .catch((error) => {
        cachedCsrfToken = null;
        throw error;
      })
      .finally(() => {
        csrfFetchPromise = null;
      });
  }
  return csrfFetchPromise;
}

apiClient.interceptors.request.use(async (config) => {
  const method = (config.method || "get").toLowerCase();
  if (MUTATING_METHODS.has(method)) {
    const existingHeader = AxiosHeaders.from(config.headers).get("X-XSRF-TOKEN");
    if (!config._csrfRetried || !existingHeader) {
      const token = await fetchCsrfToken();
      setSingleCsrfHeader(config, token);
    } else {
      setSingleCsrfHeader(config, String(existingHeader));
    }
  }
  return config;
});

apiClient.interceptors.response.use(
  (response) => response,
  async (error) => {
    const originalRequest = error?.config;
    const status = error?.response?.status;

    // Retry once if CSRF token was stale or rotated
    if (
      status === 403 &&
      originalRequest &&
      !originalRequest._csrfRetried &&
      MUTATING_METHODS.has((originalRequest.method || "").toLowerCase())
    ) {
      originalRequest._csrfRetried = true;
      cachedCsrfToken = null;
      const freshToken = await fetchCsrfToken();
      setSingleCsrfHeader(originalRequest, freshToken);
      return apiClient(originalRequest);
    }

    // Notify app when an authenticated session expires (skip auth endpoints)
    if (status === 401 && typeof unauthorizedHandler === "function") {
      const url = originalRequest?.url || "";
      if (!url.includes("/api/auth/") && !url.includes("/api/user/info")) {
        unauthorizedHandler(error);
      }
    }

    return Promise.reject(error);
  }
);

export function extractApiErrorMessage(error, fallback = "Something went wrong. Please try again.") {
  if (!error) return fallback;
  if (error.name === "CanceledError" || error.code === "ERR_CANCELED") {
    return null;
  }
  const data = error?.response?.data;
  if (typeof data?.message === "string" && data.message.trim()) {
    return data.message;
  }
  if (data?.errors && typeof data.errors === "object") {
    const firstErr = Object.values(data.errors).find((v) => typeof v === "string" && v.trim());
    if (firstErr) return firstErr;
  }
  if (error.code === "ECONNABORTED") {
    return "Request timed out. Check your connection and try again.";
  }
  if (!error.response) {
    return "Unable to reach the server. Please check your connection.";
  }
  return fallback;
}
