// Kotlin appends this fragment to its generated Webpack configuration.
// Keep the application Wasm local and publish only Skiko at a stable shared URL.
{
    const sharedAssetsOrigin = (process.env.SHARED_ASSETS_ORIGIN || "").trim();
    if (config.mode === "production" && sharedAssetsOrigin) {
        const parsedOrigin = new URL(sharedAssetsOrigin);
        if (!/^https?:$/.test(parsedOrigin.protocol) || parsedOrigin.username || parsedOrigin.password ||
            parsedOrigin.pathname !== "/" || parsedOrigin.search || parsedOrigin.hash) {
            throw new Error("SHARED_ASSETS_ORIGIN must be an HTTP(S) origin without credentials, a path, a query, or a fragment");
        }

        config.module.rules.push({
            test: /(?:^|[/\\])skiko\.wasm$/,
            type: "asset/resource",
            generator: {
                publicPath: parsedOrigin.origin + "/",
                filename: ({ module }) => {
                    const source = module.originalSource();
                    if (!source) throw new Error("Cannot hash the Skiko WebAssembly resource");
                    const digest = require("crypto").createHash("sha256").update(source.buffer()).digest("hex");
                    return "skiko/" + digest + ".wasm";
                },
            },
        });
    }
}
