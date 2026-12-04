import "server-only";
import { createHash, randomBytes } from "node:crypto";
import { createClient } from "redis";
import { IntegrationError, requireConfig } from "./config";

export interface SessionStore {
  read(key: string): Promise<string | null>;
  replace(
    key: string,
    previous: string | null,
    next: string,
    ttl: number,
  ): Promise<boolean>;
  remove(key: string): Promise<void>;
  consume(key: string): Promise<string | null>;
}

export const randomValue = () => randomBytes(32).toString("base64url");
export const opaque = (value: string | undefined): value is string =>
  typeof value === "string" && /^[\w-]{43}$/.test(value);

function newClient(settings: ReturnType<typeof requireConfig>) {
  return createClient({
    url: settings.PEOPLE_REDIS_URL,
    disableOfflineQueue: true,
    socket: {
      connectTimeout: settings.PEOPLE_REDIS_CONNECT_TIMEOUT_MS,
      reconnectStrategy: false,
    },
  });
}

let connection: Promise<ReturnType<typeof newClient>> | undefined;

async function run<T>(
  operation: (
    client: ReturnType<typeof newClient>,
    signal: AbortSignal,
  ) => Promise<T>,
) {
  const settings = requireConfig();
  try {
    if (!connection) {
      const client = newClient(settings);
      client.on("error", () => {
        if (!client.isOpen) connection = undefined;
      });
      connection = client
        .connect()
        .then(() => client)
        .catch(() => {
          connection = undefined;
          throw new IntegrationError("UNAVAILABLE");
        });
    }
    const current = connection;
    const client = await current;
    const signal = AbortSignal.timeout(
      settings.PEOPLE_REDIS_CONNECT_TIMEOUT_MS,
    );
    const deadline = Promise.withResolvers<never>();
    const abort = () => {
      if (connection === current) connection = undefined;
      if (client.isOpen) client.destroy();
      deadline.reject(new IntegrationError("UNAVAILABLE"));
    };
    signal.addEventListener("abort", abort, { once: true });
    try {
      return await Promise.race([operation(client, signal), deadline.promise]);
    } finally {
      signal.removeEventListener("abort", abort);
    }
  } catch {
    throw new IntegrationError("UNAVAILABLE");
  }
}

function key(id: string) {
  return (
    requireConfig().PEOPLE_REDIS_KEY_PREFIX +
    ":" +
    createHash("sha256").update(id).digest("hex")
  );
}

export const sessionStore: SessionStore = {
  read: (id) =>
    run((client, abortSignal) =>
      client.withCommandOptions({ abortSignal }).get(key(id)),
    ),
  remove: async (id) => {
    await run((client, abortSignal) =>
      client.withCommandOptions({ abortSignal }).del(key(id)),
    );
  },
  consume: (id) =>
    run((client, abortSignal) =>
      client.withCommandOptions({ abortSignal }).getDel(key(id)),
    ),
  replace: async (id, previous, next, ttl) =>
    (await run((client, abortSignal) =>
      client.withCommandOptions({ abortSignal }).eval(
        `local current = redis.call('GET', KEYS[1])
       if (not current and ARGV[1] == '') or current == ARGV[1] then
         redis.call('SET', KEYS[1], ARGV[2], 'PX', ARGV[3])
         return 1
       end
       return 0`,
        { keys: [key(id)], arguments: [previous ?? "", next, String(ttl)] },
      ),
    )) === 1,
};
