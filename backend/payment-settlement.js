// Private settlement primitive. NOT an HTTP handler or provider verifier.
// Only call with a receipt obtained independently from the provider's authenticated
// transaction-verification API, after checking merchant, status and order reference.
export async function settleVerifiedCoinPayment(env,receipt){
 if(env.PAYMENT_SETTLEMENT_ENABLED!=="1")return {status:"disabled"};
 const {orderId,provider,transactionId,amountMinor,currency,paidAt}=receipt||{};
 if(typeof orderId!=="string"||!/^[a-f0-9-]{36}$/.test(orderId)||typeof provider!=="string"||!/^[a-z0-9_-]{1,40}$/.test(provider)||typeof transactionId!=="string"||transactionId.length<1||transactionId.length>128||!Number.isSafeInteger(amountMinor)||amountMinor<1||amountMinor>100000000||currency!=="ETB"||!Number.isSafeInteger(paidAt)||paidAt<1||paidAt>Math.floor(Date.now()/1000)+60)return {status:"invalid"};
 const order=await env.DB.prepare("SELECT provider,amount_minor,currency,created_at,expires_at FROM coin_purchase_orders WHERE id=?").bind(orderId).first();
 if(!order||order.provider!==provider||Number(order.amount_minor)!==amountMinor||order.currency!==currency||paidAt<Number(order.created_at)||paidAt>Number(order.expires_at))return {status:"manual_review"};
 // Unique order and provider transaction constraints prevent replay or cross-order credit.
 let result;
 try{result=await env.DB.prepare("INSERT INTO verified_coin_payments(order_id,provider,provider_transaction_id,amount_minor,currency,paid_at) VALUES(?,?,?,?,?,?) ON CONFLICT DO NOTHING").bind(orderId,provider,transactionId,amountMinor,currency,paidAt).run();}
 catch(error){if(String(error?.message||error).includes("Receipt already settled"))return {status:"manual_review"};throw error;}
 if(Number(result.meta?.changes||0)===1)return {status:"credited"};
 const existing=await env.DB.prepare("SELECT order_id,provider,provider_transaction_id,amount_minor,currency,paid_at FROM verified_coin_payments WHERE order_id=?").bind(orderId).first();
 if(existing&&existing.provider===provider&&existing.provider_transaction_id===transactionId&&Number(existing.amount_minor)===amountMinor&&existing.currency===currency&&Number(existing.paid_at)===paidAt)return {status:"already_credited"};
 return {status:"manual_review"};
}
