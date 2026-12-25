# Running the site on Kubernetes

> **Untested on a cluster.** These manifests haven't been applied to a real cluster yet; we're waiting for one. What has been checked: kustomize renders them, the image builds, and it runs locked down the same way the Deployment runs it (read-only filesystem, non-root, no capabilities) against a throwaway Postgres. Expect fixes on the first deploy.

[Kustomize](https://kustomize.io/) manifests, applied with `kubectl apply -k`. The cluster must run Kubernetes 1.30 or newer: the Deployment's `preStop` uses the `sleep` action.

| Folder | What it holds |
| --- | --- |
| `base/` | The site: a Deployment, its Service (port 80 → 8080) and an Ingress |
| `components/postgres/` | Postgres 16 in the cluster (a StatefulSet with a 5Gi volume), with a NetworkPolicy that only lets the site connect. Leave it out when a managed database is used. |
| `overlays/production/` | The deployment: the `battletech-search` namespace, the image tag, the host name and TLS, and the database secret |

## The image

The `Dockerfile` at the repo root builds the jar and runs it as a non-root user. It skips the tests, which run in `./mvnw test`.

```
docker build -t ghcr.io/harageth/battletech-search:<version> .
docker push ghcr.io/harageth/battletech-search:<version>
```

Set the same tag as `newTag` in `overlays/production/kustomization.yaml`. A fixed tag per release means a restarted pod always runs the same build.

## First deploy

1. Copy `overlays/production/db.env.example` to `overlays/production/db.env` and set a real password. `db.env` is ignored by git, and kustomize turns it into the `battletech-db` secret. For a managed database, also point `DB_URL` at it and remove `components` from the overlay.
1. In `overlays/production/kustomization.yaml`, set the host name (in two places). The TLS block expects [cert-manager](https://cert-manager.io/) with a `letsencrypt` cluster issuer. Change the issuer's name to match the cluster's, or remove the `tls` and annotation patches.
1. Apply: `kubectl apply -k k8s/overlays/production`.
1. Watch it start: `kubectl -n battletech-search get pods -w`. The first start against an empty database runs every data migration (the units, `db/data`), about 5 minutes. The port only opens after that, so the pod isn't ready until then. The startup probe allows 15 minutes. Later starts take seconds.
1. **Check the site sees visitors' real addresses.** The feedback form's rate limit counts per address. If every request seems to come from one address, all visitors share one limit of 5 reports an hour, and nothing fails to say so. Open the site from two different networks (a phone off Wi-Fi works). Then check that the ingress controller's access log shows the two real public addresses, not a node's or the load balancer's private one: `kubectl -n <ingress namespace> logs deploy/<ingress controller>`. Behind a cloud load balancer this usually needs `externalTrafficPolicy: Local` on the controller's Service, or the PROXY protocol on both the load balancer and the controller. Don't turn on the controller's option to trust a client's own `X-Forwarded-For` (`use-forwarded-headers` in ingress-nginx) when nothing in front of it sets one: visitors could then claim any address.

**Changing the password:** change it in the database first (`ALTER USER battletech PASSWORD '...'`), then edit `db.env` and apply. Kustomize gives the secret a new name, which restarts both the site and the in-cluster Postgres with it. Postgres only reads the password when its volume is first created, so the `ALTER USER` is what actually changes it. In the other order, the new site pod can't log in until it's run. The old pod keeps serving meanwhile, apart from the few seconds Postgres restarts.

**Releases and the schema:** during a release the new pod runs its migrations while the old pod is still serving, so for a minute the old code runs against the new schema. A migration must not break the release before it, for example by dropping or renaming a column it still reads. Do that in two releases.

## Admin endpoints

The admin endpoints stay on 127.0.0.1:8081 inside the pod. No Service or Ingress exposes them. Reach them from your machine with a port-forward:

```
kubectl -n battletech-search port-forward deploy/battletech-search 8081:8081
curl http://localhost:8081/actuator/health
```

The import endpoint reads MegaMek files from the pod's disk, and the image has none. Re-import on a local copy instead, and ship the result as a data migration, as now.

## How it's set up, and why

- **Probes on the public port.** The kubelet can't reach the management port, so `/livez` and `/readyz` are served on 8080 too (`management.endpoint.health.probes.add-additional-paths` in `application.yml`). They answer only `{"status":"UP"}` or DOWN.
- **The visitor's address.** Behind the ingress, every request comes from the ingress controller. `SERVER_FORWARD_HEADERS_STRATEGY=NATIVE` makes Tomcat read `X-Forwarded-For`, trusting it only from private addresses (10/8, 172.16/12, 192.168/16, 100.64/10, ...). The feedback form's rate limit needs this. If the cluster's pod addresses are outside those ranges, set `SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES` to match. A visitor can't fake an address: the ingress adds the real one last in the header, and Tomcat stops at the first address it doesn't trust. The ingress controller must also see the real client, so check it on the first deploy (step 5).
- **One replica.** The word index behind autocorrect and autocomplete, and the feedback form's rate limit, are held in memory. A second pod would keep its own copy: slang added through one pod's admin endpoint wouldn't reach the other's index. A release still doesn't take the site down: the new pod is up before the old one stops (`maxSurge: 1`, `maxUnavailable: 0`). Flyway locks the database, so two pods starting together migrate one at a time.
- **Memory.** 768Mi requested and a 1.5Gi limit, with the heap at 75% of the limit (`JAVA_TOOL_OPTIONS` in the Dockerfile). The first start reads the 11MB unit migration whole, which is when it needs the most. Started against the schema alone, it used 340MB. With all the units loaded it hasn't been measured, so check `kubectl top pod` once it's running.
- **Locked down.** The site runs as a non-root user, with a read-only root filesystem (only `/tmp` can be written), no Linux capabilities and no service account token.
