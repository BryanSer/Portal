export default {
  worker: {
    name: "samedream-portal",
    entrypoint: "worker.mjs",
    compatibilityDate: "2026-09-21",
    workersDev: false,
    // Keep the existing samedream.app Custom Domain on the game Worker.
    triggers: [{ type: "fetch", zone: "samedream.app", pattern: "samedream.app/*" }],
    assets: { notFoundHandling: "none" },
    env: { ASSETS: { type: "assets" } },
  },
};
