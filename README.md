# DNPM:DIP - MTB Query Service

Components for MTB Query Service in DNPM:DIP.


**WORK IN PROGRESS**

## Similar patients

The service adds similar-patient search and explanations over MTB records at the local site.
Enable it with the JVM property `-Ddnpm.dip.similarity.enabled=true` (disabled by default).
Access requires the `mtb_similarity_search` permission, granted by the `mtb_similarity_rights` role;
this includes per-patient summaries and comparison details.
The API uses `similarity-core`; the implementation uses `similarity-dip` for indexing and audit
and `similarity-mtb` for the MTB adapter and default metric.
Audit files are written under `${dnpm.dip.data.dir}/similarity/audit/mtb/` as
`audit-YYYY-MM-DD.jsonl`, alongside the HMAC key `audit.key`.
See the [similarity library README](https://github.com/dnpm-dip/similarity/blob/main/README.md)
for configuration, metric extensions and audit details.
