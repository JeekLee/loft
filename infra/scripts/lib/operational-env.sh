# shellcheck shell=bash
# Read literal KEY=value settings without executing shell code; exported values take precedence.
loft_settings_file=${LOFT_DEPLOY_ENV_FILE:-$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)/infra/.env.prod}
# Backup/restore scripts are installed under /opt/loft/scripts/lib.
if [ ! -f "$loft_settings_file" ] && [ -f /opt/loft/.env.prod ]; then
  loft_settings_file=/opt/loft/.env.prod
fi
if [ -f "$loft_settings_file" ]; then
  while IFS= read -r loft_setting || [ -n "$loft_setting" ]; do
    [[ "$loft_setting" =~ ^([A-Z][A-Z0-9_]*)=(.*)$ ]] || continue
    loft_setting_key=${BASH_REMATCH[1]}
    loft_setting_value=${BASH_REMATCH[2]}
    if [[ ! -v "$loft_setting_key" ]]; then
      export "$loft_setting_key=$loft_setting_value"
    fi
  done <"$loft_settings_file"
fi
unset loft_settings_file loft_setting loft_setting_key loft_setting_value
