// Only the portal's files belong to this route. Preserve the original domain,
// request method, query, body and Upgrade headers for legacy game clients.
export default {
  fetch(request, env) {
    const path = new URL(request.url).pathname;
    if (path === "/" || path === "/index.html" || path === "/dream.svg" ||
        path === "/nana.svg" || path === "/migrate" || path.startsWith("/migrate/")) {
      return env.ASSETS.fetch(request);
    }
    return fetch(request);
  },
};
