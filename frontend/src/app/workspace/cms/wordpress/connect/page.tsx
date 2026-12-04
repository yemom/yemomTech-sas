"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { PasswordInput } from "@/components/password-input";
import {
  Button,
  Card,
  ErrorCallout,
  Field,
  Input,
  PageLoader,
} from "@/components/ui";
import { ApiError, errorMessage } from "@/lib/api/client";
import { useConnectWordPress, useWebsites } from "@/lib/api/hooks";
import { can } from "@/lib/api/permissions";
import {
  wordPressConnectionSchema,
  type WordPressConnectionInput,
} from "@/lib/api/schemas";
import { useAuth } from "@/lib/auth/auth-context";

export default function ConnectWordPressPage() {
  const router = useRouter();
  const { currentOrg } = useAuth();
  const orgId = currentOrg?.organizationId ?? "";
  const websites = useWebsites(orgId || null, 0);
  const connectMutation = useConnectWordPress(orgId);
  const [serverError, setServerError] = useState<string | null>(null);
  const [traceId, setTraceId] = useState<string | undefined>(undefined);

  const mayManage = currentOrg ? can(currentOrg.role, "CMS_MANAGE") : false;

  const {
    register,
    handleSubmit,
    setError,
    formState: { errors, isSubmitting },
  } = useForm<WordPressConnectionInput>({
    resolver: zodResolver(wordPressConnectionSchema),
    defaultValues: {
      websiteId: "",
      siteUrl: "",
      username: "",
      applicationPassword: "",
    },
  });

  if (!currentOrg) return <PageLoader label="Select a workspace…" />;

  if (!mayManage) {
    return (
      <div className="space-y-4">
        <h1 className="text-2xl font-bold text-slate-900">Connect WordPress</h1>
        <ErrorCallout message="You do not have permission to connect or manage CMS integrations in this workspace." />
      </div>
    );
  }

  const onSubmit = async (values: WordPressConnectionInput) => {
    setServerError(null);
    setTraceId(undefined);
    try {
      const created = await connectMutation.mutateAsync({
        websiteId: values.websiteId ? values.websiteId : null,
        siteUrl: values.siteUrl.trim(),
        username: values.username.trim(),
        applicationPassword: values.applicationPassword.trim(),
      });
      router.push(`/workspace/cms/wordpress/${created.id}`);
    } catch (err) {
      if (err instanceof ApiError) {
        setTraceId(err.traceId);
        if (err.fieldErrors) {
          for (const [field, msg] of Object.entries(err.fieldErrors)) {
            if (field === "siteUrl" || field === "username" || field === "applicationPassword") {
              setError(field, { message: msg });
            }
          }
        }
      }
      setServerError(errorMessage(err));
    }
  };

  return (
    <div className="mx-auto max-w-2xl space-y-6">
      <div>
        <div className="flex items-center gap-2 text-sm text-slate-500">
          <Link href="/workspace/cms" className="hover:text-teal-700 hover:underline">
            CMS
          </Link>
          <span>/</span>
          <span className="text-slate-700">Connect WordPress</span>
        </div>
        <h1 className="mt-1 text-2xl font-bold text-slate-900">Connect a WordPress Website</h1>
        <p className="mt-1 text-sm text-slate-500">
          Authenticate using a WordPress Application Password generated in{" "}
          <span className="font-medium text-slate-700">Users → Profile → Application Passwords</span>.
          Never enter your main WordPress login password.
        </p>
      </div>

      {serverError ? <ErrorCallout message={serverError} traceId={traceId} /> : null}

      <Card>
        <form onSubmit={handleSubmit(onSubmit)} className="space-y-4" noValidate>
          <Field
            label="Link to Registered Website (Optional)"
            htmlFor="wp-website-id"
            hint="Associate this WordPress connection with a website record in your workspace."
          >
            <select
              id="wp-website-id"
              {...register("websiteId")}
              className="block w-full rounded-lg border-0 bg-white px-3 py-2 text-sm text-slate-900 shadow-sm ring-1 ring-inset ring-slate-300 focus:ring-2 focus:ring-teal-600"
            >
              <option value="">Standalone (no linked website)</option>
              {(websites.data?.content ?? []).map((site) => (
                <option key={site.id} value={site.id}>
                  {site.name} ({site.domain})
                </option>
              ))}
            </select>
          </Field>

          <Field
            label="WordPress Site URL"
            htmlFor="wp-site-url"
            required
            error={errors.siteUrl?.message}
            hint="Base URL of the WordPress site (e.g. https://client-site.com)"
          >
            <Input
              id="wp-site-url"
              type="url"
              placeholder="https://example.com"
              invalid={Boolean(errors.siteUrl)}
              {...register("siteUrl")}
            />
          </Field>

          <Field
            label="WordPress Username"
            htmlFor="wp-username"
            required
            error={errors.username?.message}
          >
            <Input
              id="wp-username"
              autoComplete="username"
              placeholder="editor_admin"
              invalid={Boolean(errors.username)}
              {...register("username")}
            />
          </Field>

          <Field
            label="Application Password"
            htmlFor="wp-app-password"
            required
            error={errors.applicationPassword?.message}
            hint="Encrypted at rest with AES-256-GCM and never displayed again."
          >
            <PasswordInput
              id="wp-app-password"
              autoComplete="off"
              placeholder="xxxx xxxx xxxx xxxx xxxx xxxx"
              invalid={Boolean(errors.applicationPassword)}
              {...register("applicationPassword")}
            />
          </Field>

          <div className="flex items-center justify-end gap-3 pt-2">
            <Link
              href="/workspace/cms"
              className="rounded-lg px-4 py-2 text-sm font-medium text-slate-600 hover:bg-slate-100"
            >
              Cancel
            </Link>
            <Button type="submit" loading={isSubmitting || connectMutation.isPending}>
              Validate & Connect
            </Button>
          </div>
        </form>
      </Card>
    </div>
  );
}
