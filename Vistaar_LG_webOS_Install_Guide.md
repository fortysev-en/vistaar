# LG webOS TV પર Vistaar ઇન્સ્ટોલ કરવાની માર્ગદર્શિકા (Hindi & Gujarati)

---

## हिंदी (Hindi)

**LG webOS TV (2020 और उसके बाद के मॉडल / webOS 5+)** में [Vistaar](https://github.com/parmarjh/vistaar) इंस्टॉल करने के लिए आपको एक **Windows कंप्यूटर (PC/लैपटॉप)** की आवश्यकता होगी और दोनों (टीवी और कंप्यूटर) एक ही Wi-Fi/नेटवर्क से जुड़े होने चाहिए।

> ⚠️ **ध्यान दें (महत्वपूर्ण जानकारी)**
> Developer Mode में **Clear Cache Data** विकल्प को हमेशा **OFF** रखें। इसे ऑन करने से टीवी रीस्टार्ट होने पर सभी ऐप्स का डेटा (लॉगिन और पसंदीदा चैनल) डिलीट हो जाएगा।

### इंस्टॉलेशन के चरण (Steps)

1. **LG Developer अकाउंट बनाएं (कंप्यूटर या फोन पर):**
   [LG Developer वेबसाइट](https://webostv.developer.lge.com) पर जाकर एक फ्री अकाउंट बनाएं और अपना ईमेल वेरिफाई करें।
   * *Verification:* ईमेल कन्फर्मेशन के बाद आप LG Developer पोर्टल पर लॉगिन कर पाएंगे।

2. **टीवी में Developer Mode सेटअप करें (LG TV पर):**
   अपने LG TV पर **LG Content Store** खोलें, **Developer Mode** ऐप सर्च करके इंस्टॉल करें और उसे ओपन करें। अपने LG Developer अकाउंट से साइन-इन करें।
   * *Verification:* ऐप के अंदर आपको IP Address, Passphrase और कुछ टॉगल स्विच दिखाई देंगे।

3. **Dev Mode Status और Key Server ऑन करें (LG TV पर):**
   Developer Mode ऐप में **Dev Mode Status** को **ON** करें (टीवी अपने आप रीस्टार्ट होगा)। रीस्टार्ट होने के बाद फिर से Developer Mode ऐप खोलें और **Key Server** को **ON** करें। स्क्रीन पर दिख रहे **IP Address** और 6-अक्षरों के **Passphrase** (बड़े/छोटे अक्षरों का ध्यान रखें) को नोट कर लें।
   * *Verification:* स्क्रीन पर Dev Mode Status और Key Server दोनों ON दिखने चाहिए, और TV की स्क्रीन को इसी पेज पर खुला रखें।

4. **Windows PC पर इंस्टॉलर डाउनलोड और रन करें (Windows कंप्यूटर पर):**
   [Vistaar GitHub](https://github.com/parmarjh/vistaar) पेज से `Vistaar-webOS-Installer-0.4.0.zip` (या लेटेस्ट वर्जन) डाउनलोड करें और उसे एक्सट्रैक्ट (Unzip) करें। फोल्डर के अंदर `Install Vistaar.bat` पर डबल-क्लिक करें। कमांड विंडो खुलने पर टीवी का **IP Address** और **Passphrase** दर्ज करें।
   * *Verification:* प्रक्रिया पूरी होने पर स्क्रीन पर **"Done!"** लिखा आएगा और आपके LG TV की ऐप लिस्ट में **Vistaar** आइकन दिखने लगेगा।

### हर कुछ हफ्तों में जरूरी काम (Developer Mode Session)
LG TV में Developer Mode की समय-सीमा लगभग **1000 घंटे (करीब 41 दिन)** की होती है। समय खत्म होने पर टीवी रीस्टार्ट होते ही Vistaar ऐप अपने आप हट जाएगा। इससे बचने के लिए:
* हर 3–4 हफ्ते में या तो TV के Developer Mode ऐप में जाकर **EXTEND** बटन दबाएं, या कंप्यूटर पर एक्सट्रैक्ट किए गए फोल्डर में मौजूद `Extend Developer Mode.bat` फाइल को चलाएं।

*(नोट: कुछ DRM-प्रोटेक्टेड Jio चैनल अभी webOS पर नहीं चलते हैं।)*

---

## ગુજરાતી (Gujarati)

**LG webOS TV (2020 અને ત્યારબાદના મોડેલ્સ / webOS 5+)** માં [Vistaar](https://github.com/parmarjh/vistaar) ઇન્સ્ટોલ કરવા માટે તમારે એક **Windows કમ્પ્યુટર (PC અથવા લેપટોપ)** ની જરૂર પડશે અને ટીવી તથા કમ્પ્યુટર બંને એક જ Wi-Fi/નેટવર્ક સાથે જોડાયેલા હોવા જોઈએ.

> ⚠️ **ધ્યાન આપો (મહત્વપૂર્ણ સૂચના)**
> Developer Mode માં **Clear Cache Data** વિકલ્પને હંમેશા **OFF** રાખો. જો તે ON હશે, તો ટીવી રીસ્ટાર્ટ થતાની સાથે જ બધી એપ્સનો ડેટા (લોગિન અને મનપસંદ ચેનલો) ડિલીટ થઈ જશે.

### ઇન્સ્ટોલેશનના પગલાં (Steps)

1. **LG Developer એકાઉન્ટ બનાવો (કમ્પ્યુટર અથવા ફોન પર):**
   [LG Developer વેબસાઇટ](https://webostv.developer.lge.com) પર જઈને એક ફ્રી એકાઉન્ટ બનાવો અને તમારું ઈમેલ વેરિફાય કરો।
   * *Verification:* ઈમેલ કન્ફર્મેશન પછી તમે LG Developer પોર્ટલ પર લોગિન કરી શકશો.

2. **ટીવીમાં Developer Mode સેટઅપ કરો (LG TV પર):**
   તમારા LG TV પર **LG Content Store** ખોલો, **Developer Mode** એપ સર્ચ કરીને ઇન્સ્ટોલ કરો અને તેને ઓપન કરો. તમારા LG Developer એકાઉન્ટથી સાઇન-ઇન કરો.
   * *Verification:* એપની અંદર તમને IP Address, Passphrase અને કેટલાક ટૉગલ સ્વિચ દેખાશે.

3. **Dev Mode Status અને Key Server ચાલુ (ON) કરો (LG TV પર):**
   Developer Mode એપમાં **Dev Mode Status** ને **ON** કરો (ટીવી આપમેળે રીસ્ટાર્ટ થશે). રીસ્ટાર્ટ થયા પછી ફરીથી Developer Mode એપ ખોલો અને **Key Server** ને **ON** કરો. સ્ક્રીન પર દેખાતા **IP Address** અને 6-અક્ષરોના **Passphrase** (કેપિટલ/સ્મોલ અક્ષરોનું ધ્યાન રાખીને) નોંધી લો.
   * *Verification:* સ્ક્રીન પર Dev Mode Status અને Key Server બંને ON દેખાવા જોઈએ, અને TV ની સ્ક્રીનને આ જ પેજ પર ખુલ્લી રાખો.

4. **Windows PC પર ઇન્સ્ટોલર ડાઉનલોડ અને રન કરો (Windows કમ્પ્યુટર પર):**
   [Vistaar GitHub](https://github.com/parmarjh/vistaar) પેજ પરથી `Vistaar-webOS-Installer-0.4.0.zip` (અથવા લેટેસ્ટ વર્ઝન) ડાઉનલોડ કરો અને તેને એક્સટ્રેક્ટ (Unzip) કરો. ફોલ્ડરની અંદર `Install Vistaar.bat` પર ડબલ-ક્લિક કરો. કમાન્ડ વિન્ડો ખુલતા જ ટીવીનો **IP Address** અને **Passphrase** દાખલ કરો.
   * *Verification:* પ્રક્રિયા પૂર્ણ થવા પર સ્ક્રીન પર **"Done!"** લખેલું આવશે અને તમારા LG TV ની એપ લિસ્ટમાં **Vistaar** આઇકન દેખાવા લાગશે.

### દર થોડા અઠવાડિયે કરવાનું જરૂરી કામ (Developer Mode Session)
LG TV માં Developer Mode ની સમયમર્યાદા લગભગ **1000 કલાક (આશરે 41 દિવસ)** ની હોય છે. સમય પૂરો થવા પર ટીવી રીસ્ટાર્ટ થતાની સાથે જ Vistaar એપ આપમેળે નીકળી જશે. આનાથી બચવા માટે:
* દર 3–4 અઠવાડિયે કાં તો TV ના Developer Mode એપમાં જઈને **EXTEND** બટન દબાવો, અથવા કમ્પ્યુટર પર એક્સટ્રેક્ટ કરેલા ફોલ્ડરમાં રહેલી `Extend Developer Mode.bat` ફાઇલને ચલાવો.

*(નોંધ: કેટલીક DRM-પ્રોટેક્ટેડ Jio ચેનલો હજુ webOS પર ચાલતી નથી.)*
