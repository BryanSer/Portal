export default {
  worker: {
    name: "nana-web",
    entrypoint: "src/worker.ts",
    compatibilityDate: "2026-09-21",
    workersDev: false,
    domains: ["nana.samedream.app"],
    assets: {
      notFoundHandling: "single-page-application",
      runWorkerFirst: ["/api/*", "/ws/*", "/agent", "/agent.md", "/agent/*"],
    },
    env: {
      ASSETS: { type: "assets" },
      ROOMS: {
        type: "durable-object",
        worker: "nana-web",
        exportName: "NanaRoomDurableObject",
      },
    },
    exports: {
      NanaRoomDurableObject: {
        type: "durable-object",
        state: "created",
        storage: "sqlite",
      },
    },
    observability: {
      enabled: true,
    },
  },
};
