// Shows the "buy" button when a shop address is set in the admin panel.
fetch('/api/v1/info').then((r) => r.json()).then((info) => {
  const shop = document.getElementById('shop');
  if (info.shop_url) { shop.href = info.shop_url; shop.hidden = false; }
}).catch(() => {});
