"""Names to train and test on: common Nepali first names and surnames, some
English names, and the relation words people save contacts under."""

NEPALI_FIRST = """
aakash aarati aarya aashish aayush abhishek aditya ajay ajit alina alisha amar amit amrit
anil anish anita anjali anju ankit anup anusha arjun asha ashok babita babu bal bibek bijay
bikash bikram bimal bina binod binita bipin biru bishal bishnu buddha chandra deepa deepak
devendra dhiraj dilip dinesh dipa dipak dipendra durga ganesh gita gopal govinda hari hemanta
indira ishwor jamuna janak jeevan jyoti kabita kalpana kamal kamala kanchan karan keshav kiran
krishna kumar kushal laxmi lila madhav mahesh manish manisha manoj maya milan mina mohan nabin
nanda narayan niraj nirmala nisha om pabitra padam pemba prabin pradip prakash pramila prasant
pratik pratima prem puja pushpa rabin radha raj rajan rajesh raju ram ramesh ranjana ratna rekha
rita rojina roshan sabin sabina sagar sajan samir sandip sangita sanjay santosh sapana sarita
saroj shanti shikha shiva shova shyam sita smriti subash sudip sujan sujata suman sunil sunita
suraj surya sushil sushma tara tek tika tulsi umesh usha utsav yam yogendra yubaraj dawa lhakpa
ngima pasang mingma tenzing nima chhiring dorje ang phurba
"""

NEPALI_SURNAMES = """
acharya adhikari aryal basnet bhandari bhattarai bista budhathoki chaudhary dahal devkota
dhakal gautam ghimire giri gurung joshi kafle karki khadka khanal koirala lama limbu magar
maharjan malla neupane ojha pandey panta paudel pokharel poudel pradhan rai rana regmi rijal
sapkota sharma sherpa shrestha silwal subedi tamang thapa timilsina tiwari upreti yadav
"""

ENGLISH_FIRST = """
alex andrew anna ben chris daniel david emily emma george grace jack james jane john kate laura
lisa lucy mark mary matt michael nick olivia paul peter rachel robert ryan sam sarah sophie steve
tom tony victor william
"""

RELATIONS = """
mom mummy aama dad daddy buwa papa didi dai bhai baini hajuraama hajurbuwa
"""


def _words(block):
    return sorted(set(block.split()))


nepali_first = _words(NEPALI_FIRST)
nepali_surnames = _words(NEPALI_SURNAMES)
english_first = _words(ENGLISH_FIRST)
relations = _words(RELATIONS)

all_single_names = sorted(set(nepali_first + nepali_surnames + english_first + relations))
