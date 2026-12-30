#!/bin/bash
# UOP Agent Installer
# Usage: curl -fsSL https://example.com/install-agent.sh | sh -s -- --platform grpc://host:9090 --token <registration-token>

set -e

PLATFORM_URL=""
REGISTRATION_TOKEN=""
INSTALL_DIR="/usr/local/bin"
CONFIG_DIR="/etc/uop-agent"
AGENT_USER="uop-agent"
AGENT_VERSION="0.1.0-SNAPSHOT"
DOWNLOAD_BASE="https://github.com/yourorg/uop/releases/download/v${AGENT_VERSION}"

# Colors
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m'

log_info() { echo -e "${GREEN}[INFO]${NC} $1"; }
log_warn() { echo -e "${YELLOW}[WARN]${NC} $1"; }
log_error() { echo -e "${RED}[ERROR]${NC} $1"; }

usage() {
    cat <<EOF
Usage: $0 [OPTIONS]
Options:
    --platform <addr>       Platform gRPC address (host:port, e.g. monitoring.example.com:9090)
    --token <token>         Registration token (required for first run)
    --jar-url <url>         Direct URL to the agent JAR (overrides --download-base)
    --download-base <url>   Base URL for release downloads
    --install-dir <path>    Installation directory (default: /usr/local/bin)
    --config-dir <path>     Config directory (default: /etc/uop-agent)
    --user <user>           Service user (default: uop-agent)
    --version <ver>         Agent version to install
    -h, --help              Show this help
EOF
}

# Parse arguments
while [[ $# -gt 0 ]]; do
    case $1 in
        --platform) PLATFORM_URL="$2"; shift 2 ;;
        --token) REGISTRATION_TOKEN="$2"; shift 2 ;;
        --jar-url) JAR_URL_OVERRIDE="$2"; shift 2 ;;
        --download-base) DOWNLOAD_BASE="$2"; shift 2 ;;
        --install-dir) INSTALL_DIR="$2"; shift 2 ;;
        --config-dir) CONFIG_DIR="$2"; shift 2 ;;
        --user) AGENT_USER="$2"; shift 2 ;;
        --version) AGENT_VERSION="$2"; shift 2 ;;
        -h|--help) usage; exit 0 ;;
        *) log_error "Unknown option: $1"; usage; exit 1 ;;
    esac
done

if [[ -z "$PLATFORM_URL" ]]; then
    log_error "Platform URL is required (--platform)"
    usage
    exit 1
fi

# Detect OS
OS="$(uname -s | tr '[:upper:]' '[:lower:]')"
ARCH="$(uname -m)"
case $ARCH in
    x86_64) ARCH="amd64" ;;
    aarch64|arm64) ARCH="arm64" ;;
    *) log_error "Unsupported architecture: $ARCH"; exit 1 ;;
esac

# AgentLauncher expects host:port; accept and strip scheme prefixes.
case "$PLATFORM_URL" in
    grpc://*) PLATFORM_URL="${PLATFORM_URL#grpc://}" ;;
    http://*) log_warn "--platform should be a gRPC address (host:port); stripping http://"; PLATFORM_URL="${PLATFORM_URL#http://}" ;;
    https://*) log_warn "--platform should be a gRPC address (host:port); stripping https://"; PLATFORM_URL="${PLATFORM_URL#https://}" ;;
esac

log_info "Installing UOP Agent ${AGENT_VERSION} for ${OS}/${ARCH}"

# Check if running as root for system install
if [[ $EUID -ne 0 ]]; then
    log_error "This installer must be run as root (use sudo)"
    exit 1
fi

# Check for Java 21+ (required to run the agent)
JAVA_CMD=""
if command -v java &>/dev/null; then
    JAVA_VERSION=$(java -version 2>&1 | head -1 | grep -oE '[0-9]+\.[0-9]+' | head -1)
    if [[ -n "$JAVA_VERSION" ]] && [[ "$JAVA_VERSION" =~ ^21\.[0-9]+$ ]]; then
        JAVA_CMD="java"
    fi
fi

if [[ -z "$JAVA_CMD" ]]; then
    log_warn "Java 21+ is required to run the UOP agent but was not found."
    read -p "Install Java 21 now? (y/n) " -n 1 -r
    echo
    if [[ ! $REPLY =~ ^[Yy]$ ]]; then
        log_error "Java 21 is required. Install it manually and re-run this installer."
        exit 1
    fi

    # Download Adoptium Temurin JRE 21 tarball (no package manager needed)
    JAVA_INSTALL_DIR="/opt/uop-agent-jre"
    case "$ARCH" in
        amd64) ADOPTIUM_ARCH="x64" ;;
        arm64) ADOPTIUM_ARCH="aarch64" ;;
        *) log_error "Unsupported architecture for Adoptium JRE: $ARCH"; exit 1 ;;
    esac

    # NOTE: Update this version when a newer Temurin 21 release is available
    ADOPTIUM_VERSION="jdk-21.0.5%2B11"
    ADOPTIUM_FILE="OpenJDK21U-jre_${ADOPTIUM_ARCH}_linux_hotspot_21.0.5_11.tar.gz"
    ADOPTIUM_URL="https://github.com/adoptium/temurin21-binaries/releases/download/${ADOPTIUM_VERSION}/${ADOPTIUM_FILE}"

    log_info "Downloading Adoptium JRE 21 from ${ADOPTIUM_URL}..."
    mkdir -p "$JAVA_INSTALL_DIR"
    curl -fsSL "$ADOPTIUM_URL" -o "/tmp/${ADOPTIUM_FILE}" || {
        log_error "Failed to download Adoptium JRE tarball"
        exit 1
    }

    log_info "Extracting JRE to ${JAVA_INSTALL_DIR}..."
    tar -xzf "/tmp/${ADOPTIUM_FILE}" -C "$JAVA_INSTALL_DIR" --strip-components=1 || {
        log_error "Failed to extract JRE tarball"
        exit 1
    }
    rm -f "/tmp/${ADOPTIUM_FILE}"

    JAVA_CMD="${JAVA_INSTALL_DIR}/bin/java"
    log_info "Java 21 installed at ${JAVA_CMD}"
fi
log_info "Using Java: $JAVA_CMD ($("$JAVA_CMD" -version 2>&1 | head -1))"

# Create agent user
if ! id "$AGENT_USER" &>/dev/null; then
    log_info "Creating user: $AGENT_USER"
    useradd -r -s /bin/false -d /var/lib/uop-agent "$AGENT_USER"
fi

# Create directories
mkdir -p "$INSTALL_DIR" "$CONFIG_DIR" "/var/lib/uop-agent" "/var/log/uop-agent"
chown -R "$AGENT_USER:$AGENT_USER" "/var/lib/uop-agent" "/var/log/uop-agent"

# Download agent JAR
JAR_NAME="uop-agent-sdk-${AGENT_VERSION}-standalone.jar"
if [[ -n "${JAR_URL_OVERRIDE:-}" ]]; then
    JAR_URL="${JAR_URL_OVERRIDE}"
else
    JAR_URL="${DOWNLOAD_BASE}/${JAR_NAME}"
fi
JAR_PATH="${INSTALL_DIR}/${JAR_NAME}"

log_info "Downloading agent from ${JAR_URL}"
curl -fsSL "$JAR_URL" -o "$JAR_PATH" || {
    log_error "Failed to download agent JAR"
    exit 1
}
chmod 755 "$JAR_PATH"

# Create symlink
ln -sf "$JAR_PATH" "${INSTALL_DIR}/uop-agent"

# Create config file
cat > "${CONFIG_DIR}/agent.yaml" <<EOF
platform:
  url: "${PLATFORM_URL}"
agent:
  credential_path: "/var/lib/uop-agent/credentials"
EOF
chmod 640 "${CONFIG_DIR}/agent.yaml"
chown "$AGENT_USER:$AGENT_USER" "${CONFIG_DIR}/agent.yaml"

# Create systemd service
cat > /etc/systemd/system/uop-agent.service <<EOF
[Unit]
Description=UOP Monitoring Agent
After=network.target

[Service]
Type=simple
User=${AGENT_USER}
Group=${AGENT_USER}
ExecStart=${JAVA_CMD} -jar ${INSTALL_DIR}/uop-agent-sdk-${AGENT_VERSION}-standalone.jar --platform ${PLATFORM_URL} ${REGISTRATION_TOKEN:+--token ${REGISTRATION_TOKEN}} --config ${CONFIG_DIR}/agent.yaml
Restart=always
RestartSec=10
StandardOutput=journal
StandardError=journal
SyslogIdentifier=uop-agent

# Security
NoNewPrivileges=true
PrivateTmp=true
ProtectSystem=strict
ProtectHome=true
ReadWritePaths=/var/lib/uop-agent /var/log/uop-agent

[Install]
WantedBy=multi-user.target
EOF

# Reload systemd and enable
systemctl daemon-reload
systemctl enable uop-agent

log_info "Installation complete!"
log_info "Start agent with: systemctl start uop-agent"
log_info "View logs with: journalctl -u uop-agent -f"