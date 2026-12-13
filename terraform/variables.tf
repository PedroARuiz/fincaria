variable "app_name" {
  type        = string
  default     = "fincaria"
  description = "Globally-unique Fly application name (matches app in fly.toml)."
}

variable "fly_org" {
  type        = string
  default     = "personal"
  description = "Slug of the Fly organization that owns the app."
}
