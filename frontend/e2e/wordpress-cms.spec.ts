import http from "node:http";
import { expect, test } from "@playwright/test";

const PASSWORD = "Correct-Horse-9!";

interface MockPost {
  id: number;
  title: string;
  content: string;
  status: string;
  slug: string;
  link: string;
}

function startMockWordPressServer(): Promise<{
  url: string;
  close: () => Promise<void>;
}> {
  const posts = new Map<number, MockPost>();
  let nextId = 1;

  const server = http.createServer((req, res) => {
    const reqUrl = new URL(req.url ?? "/", "http://127.0.0.1");
    const path = reqUrl.pathname;

    const sendJson = (status: number, body: unknown, extraHeaders?: Record<string, string>) => {
      res.writeHead(status, {
        "Content-Type": "application/json",
        ...extraHeaders,
      });
      res.end(JSON.stringify(body));
    };

    if (path === "/wp-json" || path === "/wp-json/") {
      return sendJson(200, { name: "E2E Mock WordPress", url: `http://${req.headers.host}` });
    }

    if (path === "/wp-json/wp/v2/users/me") {
      const auth = req.headers.authorization ?? "";
      const expected = "Basic " + Buffer.from("wpadmin:valid-app-pass").toString("base64");
      if (auth !== expected) {
        return sendJson(401, { code: "incorrect_password", message: "Invalid credentials" });
      }
      return sendJson(200, { id: 1, name: "WP Admin", username: "wpadmin" });
    }

    if (path === "/wp-json/wp/v2/posts" && req.method === "GET") {
      const list = Array.from(posts.values()).map((p) => ({
        id: p.id,
        date: "2026-11-25T10:00:00",
        modified: "2026-11-25T10:00:00",
        slug: p.slug,
        status: p.status,
        link: p.link,
        title: { raw: p.title, rendered: p.title },
        content: { raw: p.content, rendered: p.content },
        excerpt: { raw: "", rendered: "" },
        author: 1,
        featured_media: 0,
      }));
      return sendJson(200, list, {
        "X-WP-Total": String(list.length),
        "X-WP-TotalPages": "1",
      });
    }

    if (path === "/wp-json/wp/v2/posts" && req.method === "POST") {
      let raw = "";
      req.on("data", (chunk) => (raw += chunk));
      req.on("end", () => {
        const body = JSON.parse(raw || "{}") as Record<string, string>;
        const id = nextId++;
        const post: MockPost = {
          id,
          title: body.title ?? "Untitled",
          content: body.content ?? "",
          status: body.status ?? "draft",
          slug: body.slug ?? `post-${id}`,
          link: `http://${req.headers.host}/?p=${id}`,
        };
        posts.set(id, post);
        return sendJson(201, {
          id: post.id,
          date: "2026-11-25T10:00:00",
          modified: "2026-11-25T10:00:00",
          slug: post.slug,
          status: post.status,
          link: post.link,
          title: { raw: post.title, rendered: post.title },
          content: { raw: post.content, rendered: post.content },
          excerpt: { raw: "", rendered: "" },
          author: 1,
          featured_media: 0,
        });
      });
      return;
    }

    const postMatch = path.match(/^\/wp-json\/wp\/v2\/posts\/(\d+)$/);
    if (postMatch) {
      const id = Number(postMatch[1]);
      const existing = posts.get(id);
      if (!existing) {
        return sendJson(404, { code: "rest_post_invalid_id", message: "Not found" });
      }
      if (req.method === "GET") {
        return sendJson(200, {
          id: existing.id,
          date: "2026-11-25T10:00:00",
          modified: "2026-11-25T10:00:00",
          slug: existing.slug,
          status: existing.status,
          link: existing.link,
          title: { raw: existing.title, rendered: existing.title },
          content: { raw: existing.content, rendered: existing.content },
          excerpt: { raw: "", rendered: "" },
          author: 1,
          featured_media: 0,
        });
      }
      if (req.method === "POST") {
        let raw = "";
        req.on("data", (chunk) => (raw += chunk));
        req.on("end", () => {
          const body = JSON.parse(raw || "{}") as Record<string, string>;
          if (body.title !== undefined) existing.title = body.title;
          if (body.content !== undefined) existing.content = body.content;
          if (body.status !== undefined) existing.status = body.status;
          return sendJson(200, {
            id: existing.id,
            date: "2026-11-25T10:00:00",
            modified: "2026-11-25T10:00:00",
            slug: existing.slug,
            status: existing.status,
            link: existing.link,
            title: { raw: existing.title, rendered: existing.title },
            content: { raw: existing.content, rendered: existing.content },
            excerpt: { raw: "", rendered: "" },
            author: 1,
            featured_media: 0,
          });
        });
        return;
      }
    }

    return sendJson(404, { code: "rest_no_route", message: "No route" });
  });

  return new Promise((resolve) => {
    server.listen(0, "127.0.0.1", () => {
      const addr = server.address();
      const port = typeof addr === "object" && addr ? addr.port : 0;
      resolve({
        url: `http://127.0.0.1:${port}`,
        close: () => new Promise<void>((res) => server.close(() => res())),
      });
    });
  });
}

test("CMS workspace renders empty state, validates connection form, and enforces auth", async ({
  page,
}) => {
  test.setTimeout(90_000);
  const email = `cms-e2e-${Date.now()}-${Math.random().toString(36).slice(2, 8)}@example.et`;

  await page.goto("/register");
  await page.getByLabel("First name").fill("CMS");
  await page.getByLabel("Last name").fill("Owner");
  await page.getByLabel("Email").fill(email);
  await page.getByLabel("Password").fill(PASSWORD);
  await page.getByRole("button", { name: "Create account" }).click();

  await expect(page).toHaveURL(/\/onboarding$/);
  await page.getByLabel("Organization name").fill("CMS Agency PLC");
  await page.getByRole("button", { name: "Create workspace" }).click();
  await expect(page).toHaveURL(/\/workspace$/);

  await page.getByRole("link", { name: "CMS", exact: true }).click();
  await expect(page).toHaveURL(/\/workspace\/cms$/);
  await expect(page.getByRole("heading", { name: "No WordPress sites connected" })).toBeVisible();

  await page.getByRole("link", { name: "Connect WordPress" }).first().click();
  await expect(page).toHaveURL(/\/workspace\/cms\/wordpress\/connect$/);
  await page.getByRole("button", { name: "Validate & Connect" }).click();
  await expect(page.getByText("WordPress site URL is required.")).toBeVisible();
});

test("WordPress full lifecycle when loopback test server is allowed", async ({ page }) => {
  test.skip(
    process.env.E2E_WP_LOOPBACK !== "true",
    "Set E2E_WP_LOOPBACK=true with WORDPRESS_ALLOW_LOOPBACK_FOR_TEST=true on backend to run live loopback mock WP E2E",
  );

  const wp = await startMockWordPressServer();
  try {
    const email = `cms-wp-${Date.now()}@example.et`;
    await page.goto("/register");
    await page.getByLabel("First name").fill("WP");
    await page.getByLabel("Last name").fill("Editor");
    await page.getByLabel("Email").fill(email);
    await page.getByLabel("Password").fill(PASSWORD);
    await page.getByRole("button", { name: "Create account" }).click();

    await expect(page).toHaveURL(/\/onboarding$/);
    await page.getByLabel("Organization name").fill("WP E2E Agency");
    await page.getByRole("button", { name: "Create workspace" }).click();
    await expect(page).toHaveURL(/\/workspace$/);

    await page.goto("/workspace/cms/wordpress/connect");
    await page.getByLabel("WordPress Site URL").fill(wp.url);
    await page.getByLabel("WordPress Username").fill("wpadmin");
    await page.getByLabel("Application Password").fill("valid-app-pass");
    await page.getByRole("button", { name: "Validate & Connect" }).click();

    await expect(page).toHaveURL(/\/workspace\/cms\/wordpress\/[0-9a-f-]+$/);
    await expect(page.getByRole("heading", { name: "E2E Mock WordPress" })).toBeVisible();

    await page.getByRole("link", { name: "Manage Posts" }).click();
    await page.getByRole("link", { name: "New Post" }).click();
    await page.getByLabel("Title").fill("E2E Draft Post");
    await page.getByLabel("Content (HTML / Gutenberg blocks)").fill("<p>Initial draft</p>");
    await page.getByRole("button", { name: "Save Draft" }).click();
    await expect(page).toHaveURL(/\/posts\/\d+\/edit$/);

    await page.getByRole("button", { name: "Publish" }).click();
    await page.getByRole("button", { name: "Confirm Publish" }).click();
    await expect(page.getByText("Post published to WordPress.")).toBeVisible();
  } finally {
    await wp.close();
  }
});
