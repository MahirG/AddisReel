// Server-only primitives. No client payment receipt, ad completion or amount is trusted.
export async function spendEpisodeCoins(env,{viewerId,seriesId,episodeNumber,eventId,quotedCoins}){
 if(!/^[a-f0-9]{64}$/.test(viewerId)||!Number.isSafeInteger(episodeNumber)||episodeNumber<1||!Number.isSafeInteger(quotedCoins)||quotedCoins<1||typeof eventId!=="string"||eventId.length>128)throw Error("Invalid spend");
 // Single SQLite statement + trigger: grant and debit commit or roll back together.
 // Quoted price must match current policy; the caller first checks publication and access.
 const result=await env.DB.prepare(`INSERT INTO viewer_coin_ledger(event_id,viewer_id,delta,series_id,episode_number)
 SELECT ?,a.viewer_id,-p.coins,p.series_id,? FROM viewer_coin_accounts a JOIN series_coin_prices p ON p.series_id=?
 WHERE a.viewer_id=? AND a.balance>=p.coins AND p.coins=?
 AND NOT EXISTS(SELECT 1 FROM viewer_access_grants g WHERE g.viewer_id=a.viewer_id AND g.series_id=p.series_id AND (g.episode_number=? OR (g.kind='pass' AND g.episode_number IS NULL)) AND g.starts_at<=unixepoch() AND (g.expires_at IS NULL OR g.expires_at>unixepoch()) AND g.revoked_at IS NULL)
 ON CONFLICT DO NOTHING`).bind(eventId,episodeNumber,seriesId,viewerId,quotedCoins,episodeNumber).run();
 return {charged:Number(result.meta?.changes||0)===1};
}
