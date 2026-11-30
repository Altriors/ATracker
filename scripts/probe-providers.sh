#!/bin/bash
# Round 6: Kitsu content negotiation (HTTP 406 on the phone) and bulk MAL-id mapping.
UA="ATracker-probe/0.1"
echo "### Kitsu with Accept: application/json (what the app sent)"
curl -s -m 25 -o /dev/null -w 'HTTP %{http_code}\n' -A "$UA" -H 'Accept: application/json' "https://kitsu.io/api/edge/anime?filter%5Btext%5D=attack%20on%20titan&page%5Blimit%5D=2"
echo "### Kitsu with Accept: application/vnd.api+json"
curl -s -m 25 -w ' [HTTP %{http_code}]\n' -A "$UA" -H 'Accept: application/vnd.api+json' "https://kitsu.io/api/edge/anime?filter%5Btext%5D=attack%20on%20titan&page%5Blimit%5D=2" | jq -c '[.data[]?|{id,t:.attributes.canonicalTitle,sub:.attributes.subtype,eps:.attributes.episodeCount,img:.attributes.posterImage.large}]' | head -c 700; echo
echo "### Kitsu manga search with vnd.api+json (novel)"
curl -s -m 25 -A "$UA" -H 'Accept: application/vnd.api+json' "https://kitsu.io/api/edge/manga?filter%5Btext%5D=lord%20of%20the%20mysteries&filter%5Bsubtype%5D=novel&page%5Blimit%5D=2" | jq -c '[.data[]?|{id,t:.attributes.canonicalTitle,ch:.attributes.chapterCount}]' | head -c 500; echo
echo "### Kitsu mappings, MANY MAL anime ids at once, include item"
curl -s -m 25 -w ' [HTTP %{http_code}]\n' -A "$UA" -H 'Accept: application/vnd.api+json' -G "https://kitsu.io/api/edge/mappings" --data-urlencode "filter[externalSite]=myanimelist/anime" --data-urlencode "filter[externalId]=16498,5114,38101" --data-urlencode "include=item" --data-urlencode "page[limit]=20" | jq -c '{n:(.data|length),map:[.data[]?|{ext:.attributes.externalId,item:.relationships.item.data}],inc:[.included[]?|{id,t:.attributes.canonicalTitle,img:.attributes.posterImage.small}]}' | head -c 900; echo
echo "### Kitsu mappings, manga ids"
curl -s -m 25 -A "$UA" -H 'Accept: application/vnd.api+json' -G "https://kitsu.io/api/edge/mappings" --data-urlencode "filter[externalSite]=myanimelist/manga" --data-urlencode "filter[externalId]=86337,44347" --data-urlencode "include=item" --data-urlencode "page[limit]=20" | jq -c '{n:(.data|length),inc:[.included[]?|{id,t:.attributes.canonicalTitle,sub:.attributes.subtype}]}' | head -c 600; echo
echo "### AniList raw reply for Attack on Titan, from a GitHub runner (for comparison with the phone)"
curl -s -m 25 -A "$UA" -H 'Content-Type: application/json' -d '{"query":"query($q:String){Page(perPage:3){media(search:$q,type:ANIME){id title{romaji} coverImage{large}}}}","variables":{"q":"Attack on Titan"}}' https://graphql.anilist.co | head -c 500; echo
