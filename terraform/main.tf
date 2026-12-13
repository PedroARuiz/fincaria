# Fincaria infrastructure as code (first, minimal module).
#
# Scope: Terraform owns the Fly *application* resource (its existence and owning
# organization), declared as code. Image deploys stay with `flyctl deploy` driven
# from fly.toml (and later CI). This split is deliberate: letting Terraform also
# manage the running machine image would fight flyctl over the same resource and
# cause constant drift. So Terraform describes the durable infrastructure, flyctl
# ships the app onto it.

provider "fly" {
  # The API token is read from the FLY_API_TOKEN environment variable; it is a
  # secret and is never hardcoded here. Create one with:  fly tokens create org
}

resource "fly_app" "fincaria" {
  name = var.app_name
  org  = var.fly_org
}
