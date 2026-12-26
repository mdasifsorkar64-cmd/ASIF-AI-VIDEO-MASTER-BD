# ASIF AI VIDEO MASTER BD

বাংলা AI কার্টুন ও YouTube Shorts তৈরির Android অ্যাপের ভিত্তি।

## বর্তমান অবস্থা
এটি প্রাথমিক Android UI ও build pipeline। বাস্তব AI ভিডিও/ভয়েস তৈরির জন্য পরবর্তী ধাপে নিরাপদ backend এবং অনুমোদিত AI provider যুক্ত করতে হবে। কোনো API key অ্যাপের মধ্যে রাখা হবে না।

## ফিচার পরিকল্পনা
- বাংলা prompt দিয়ে গল্প ও দৃশ্যের পরিকল্পনা
- 9:16 Shorts প্রিসেট
- কার্টুন স্টাইল ও ভিডিও দৈর্ঘ্য নির্বাচন
- AI provider সংযোগের প্রস্তুতি
- Preview, export এবং পরে অনুমোদিত YouTube upload
- মান যাচাইয়ের ধাপ

## Build
GitHub Actions-এ Android Debug APK build workflow রয়েছে। workflow শেষ হলে Actions > সংশ্লিষ্ট run > Artifacts থেকে APK পাওয়া যাবে।
