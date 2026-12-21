#!/usr/bin/env bash
set -euo pipefail
[[ $EUID == 0 ]]
key=${DEPLOY_PUBLIC_KEY:?Path to deploy public key}
# Read public-key text only. A private key file can also have a valid fingerprint.
fingerprint=$(ssh-keygen -lf - <"$key")
[[ -n $fingerprint && $fingerprint != *$'\n'* ]]
if grep -q 'PRIVATE KEY' "$key"; then exit 1; fi
export DEBIAN_FRONTEND=noninteractive
apt-get update
apt-get install -y sudo ufw fail2ban unattended-upgrades curl ca-certificates gettext-base jq
id deploy >/dev/null 2>&1 || useradd -m -s /bin/bash deploy
usermod -aG sudo deploy
home=$(getent passwd deploy | cut -d: -f6)
[[ $home == /home/deploy ]]
authorized="$home/.ssh/authorized_keys"
install -d -m 700 -o deploy -g deploy "$home/.ssh"
install -m 600 -o deploy -g deploy "$key" "$authorized"
installed=$(sudo -u deploy ssh-keygen -lf "$authorized")
[[ $installed == "$fingerprint" ]]
if [[ $(passwd -S deploy | awk '{print $2}') != P ]]; then
  echo 'Set a local sudo password for deploy'
  passwd deploy
fi
cat >/etc/ssh/sshd_config.d/00-vehub.conf <<'SSH'
PermitRootLogin no
PubkeyAuthentication yes
PasswordAuthentication no
KbdInteractiveAuthentication no
SSH
sshd -t
effective=$(sshd -T)
for setting in 'port 22' 'permitrootlogin no' 'pubkeyauthentication yes' 'passwordauthentication no' 'kbdinteractiveauthentication no'; do
  grep -Fxq "$setting" <<<"$effective"
done
ufw allow 22/tcp
ufw default deny incoming
ufw allow 80/tcp
ufw allow 443/tcp
ufw allow in on cni0
ufw allow in on flannel.1
ufw deny 6443/tcp
ufw --force enable
printf '[sshd]\nenabled = true\nbackend = systemd\n' >/etc/fail2ban/jail.d/vehub.local
printf 'APT::Periodic::Update-Package-Lists "1";\nAPT::Periodic::Unattended-Upgrade "1";\n' >/etc/apt/apt.conf.d/20auto-upgrades
systemctl enable --now unattended-upgrades fail2ban
systemctl restart fail2ban
if [[ ! -e /swap-vehub ]]; then
  (umask 077; dd if=/dev/zero of=/swap-vehub bs=1M count=4096 status=none)
  mkswap /swap-vehub
fi
swapon --show=NAME --noheadings | grep -Fxq /swap-vehub || swapon /swap-vehub
grep -q '^/swap-vehub ' /etc/fstab || echo '/swap-vehub none swap sw 0 0' >>/etc/fstab
cat >/etc/sysctl.d/90-vehub.conf <<'SYS'
vm.swappiness=10
net.ipv4.ip_forward=1
net.ipv4.conf.all.accept_redirects=0
net.ipv4.conf.default.accept_redirects=0
net.ipv4.tcp_syncookies=1
SYS
sysctl -p /etc/sysctl.d/90-vehub.conf
systemctl reload ssh
echo 'Keep this SSH session open. In a second terminal run ssh deploy@VPS and sudo -v before exiting.'
