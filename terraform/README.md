# Terraform — fincaria infrastructure

A minimal, first Infrastructure-as-Code module for the project. It declares the
**Fly application** resource (its existence and owning organization) as code.

## Scope and the flyctl / Terraform split

Terraform here owns only the durable *application* resource. **Image deploys stay
with `flyctl deploy`** (driven from the repo-root `fly.toml`, and later CI).

This split is deliberate: if Terraform also managed the running machine's image,
it would fight `flyctl` over the same resource on every deploy and produce
constant state drift. So Terraform describes the infrastructure that rarely
changes, and `flyctl` ships the application onto it.

## Prerequisites

- [Terraform](https://developer.hashicorp.com/terraform/install) >= 1.6
- A Fly API token, exported as an environment variable (never commit it):

  ```sh
  export FLY_API_TOKEN="$(fly tokens create org)"
  ```

## Usage

The app already exists (it was first created with `fly apps create`), so adopt it
into Terraform state with `import` rather than creating a duplicate:

```sh
terraform init
terraform import fly_app.fincaria fincaria   # <app_name>
terraform plan                               # should report no changes
```

From then on:

```sh
terraform plan
terraform apply
```

## Variables

| Variable   | Default      | Description                                  |
|------------|--------------|----------------------------------------------|
| `app_name` | `fincaria`   | Fly app name (must match `app` in fly.toml). |
| `fly_org`  | `personal`   | Slug of the owning Fly organization.         |

Override via a gitignored `terraform.tfvars` or `-var` flags.

## Files

- `versions.tf` — Terraform and provider version constraints.
- `main.tf` — provider config + the `fly_app` resource.
- `variables.tf` / `outputs.tf` — inputs and outputs.
- `.terraform.lock.hcl` — provider lock (committed, pins exact versions).

State files (`*.tfstate*`) and `terraform.tfvars` are gitignored: they can hold
secrets and environment-specific values.
