import createNextIntlPlugin from "next-intl/plugin";
import type { NextConfig } from "next";

const config: NextConfig = {
  cacheComponents: false,
  poweredByHeader: false,
};

export default createNextIntlPlugin("./src/i18n/request.ts")(config);
